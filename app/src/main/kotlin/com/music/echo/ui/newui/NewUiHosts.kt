package iad1tya.echo.music.ui.newui

import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavController
import iad1tya.echo.music.constants.PlayerBackgroundStyle
import iad1tya.echo.music.models.MediaMetadata
import iad1tya.echo.music.ui.component.BottomSheetState
import iad1tya.echo.music.ui.tv.SaveSearchHistoryCover
import iad1tya.echo.music.ui.utils.AuraTvFocusScope
import iad1tya.echo.music.viewmodels.OnlineSearchViewModel
import iad1tya.echo.music.viewmodels.StatsViewModel
import iad1tya.echo.music.viewmodels.TopPlaylistViewModel

/**
 * # The hosts of the Aura screens
 *
 * Every call site in the app (NavigationBuilder, MainActivity, the player) points at a `*Host` below.
 * Each host runs [AuraPaletteSync] ahead of its screen, so the screen composes with the resolved
 * palette in the same pass (it is idempotent: several hosts at once cost three comparisons), and then
 * draws the Aura screen. The classic interface and its per-screen gate were deleted on 2026-12-02.
 */

// ── 1. Reproductor ────────────────────────────────────────────────────────────────────────────────

/**
 * Full player + mini player (they are the same composable at two sheet positions).
 *
 * Reminder from the inventory: the player is already THIRTEEN shapes (`useNewPlayerDesign`, the mini
 * player design, four progress-bar implementations, audio/video/canvas, orientation, device class).
 * The new player is ONE MORE shape, selected here — it does not replace any of the thirteen.
 *
 * Non-negotiable content for the new shape: the artwork area hosts **video** (canvas is content, the
 * owner demanded it), the five quick-access icons sit under the transport, the engine status bar
 * (EQ / V.SEGURO / dBFS) is pinned to the bottom, and ~55 undocumented gestures survive — including
 * the DESTRUCTIVE one: dragging the sheet down past the threshold stops playback and wipes the queue.
 */
@Composable
fun BottomSheetPlayerHost(
    state: BottomSheetState,
    navController: NavController,
    pureBlack: Boolean,
    modifier: Modifier = Modifier,
) {
    // D-002 (owner 2026-11-22): the classic BottomSheetPlayer is gone. AuraPaletteSync runs ahead of the player.
    // Row 1024: the full-screen player keeps today's type (the mini player's two lines follow the app's).
    AuraKeepTodayFace {
    AuraPaletteSync()
    AuraPlayer(
        state = state,
        navController = navController,
        pureBlack = pureBlack,
        modifier = modifier,
    )
    }
}

// ── 2. Menú del reproductor ───────────────────────────────────────────────────────────────────────

/**
 * The merged player menu (REPRODUCCIÓN / BIBLIOTECA / IR A / MÁS).
 *
 * **Two live menus exist today and they do NOT contain the same entries.** `OldPlayerMenu` is the real
 * player menu; `PlayerMenu` is reachable ONLY from the Queue and is the ONLY place that has *Modo
 * ambiente*, *Ecualizador* and *Velocidad y tono*. The render merges them, so the new menu must carry
 * entries from BOTH or those three vanish. The audio-output picker is likewise reachable only from the
 * Queue in the old player design — carry it too.
 *
 * `AuraPlayerMenu` carries the entries of both.
 */
@Composable
fun PlayerMenuHost(
    mediaMetadata: MediaMetadata?,
    navController: NavController,
    playerBottomSheetState: BottomSheetState,
    onShowDetailsDialog: () -> Unit,
    onDismiss: () -> Unit,
    followDoor: PlayerFollowDoor? = null,
    fromPlayer: Boolean = false,
    playerExtras: (@Composable () -> AuraPlayerMenuExtras)? = null,
) {
    AuraPaletteSync()
    // Row 1024: the player's menu keeps today's type.
    AuraKeepTodayFace {
    // Row 897: the menu's own rows draw the TV remote's focus ring (nothing on touch).
    AuraTvFocusScope {
        AuraPlayerMenu(
            mediaMetadata = mediaMetadata,
            navController = navController,
            playerBottomSheetState = playerBottomSheetState,
            onShowDetailsDialog = onShowDetailsDialog,
            onDismiss = onDismiss,
            followDoor = followDoor,
            fromPlayer = fromPlayer,
            playerExtras = playerExtras,
        )
    }
    }
}

// ── 3. Cola ───────────────────────────────────────────────────────────────────────────────────────

/**
 * The queue sheet: "tu lista" and the infinite radio visually separated, a visible drag handle on
 * every row, swipe-to-remove with Undo, drag-to-reorder, and the audio-output picker.
 */
@Composable
fun QueueHost(
    state: BottomSheetState,
    playerBottomSheetState: BottomSheetState,
    navController: NavController,
    background: Color,
    onBackgroundColor: Color,
    textBackgroundColor: Color,
    textButtonColor: Color,
    iconButtonColor: Color,
    pureBlack: Boolean,
    showInlineLyrics: Boolean,
    modifier: Modifier = Modifier,
    playerBackground: PlayerBackgroundStyle = PlayerBackgroundStyle.DEFAULT,
    onToggleLyrics: () -> Unit = {},
    onMore: () -> Unit = {},
    followDoor: PlayerFollowDoor? = null,
    newDesignBar: (@Composable (interactive: Boolean, openQueue: () -> Unit) -> Unit)? = null,
    newDesignGround: Boolean = false,
) {
    AuraPaletteSync()
    // Row 1024: the player's queue keeps today's type.
    AuraKeepTodayFace {
    AuraQueue(
        state = state,
        playerBottomSheetState = playerBottomSheetState,
        navController = navController,
        modifier = modifier,
        background = background,
        onBackgroundColor = onBackgroundColor,
        textBackgroundColor = textBackgroundColor,
        textButtonColor = textButtonColor,
        iconButtonColor = iconButtonColor,
        pureBlack = pureBlack,
        showInlineLyrics = showInlineLyrics,
        playerBackground = playerBackground,
        onToggleLyrics = onToggleLyrics,
        onMore = onMore,
        followDoor = followDoor,
        newDesignBar = newDesignBar,
        newDesignGround = newDesignGround,
    )
    }
}

// ── 4. Inicio ─────────────────────────────────────────────────────────────────────────────────────

@Composable
fun HomeScreenHost(
    navController: NavController,
    snackbarHostState: SnackbarHostState,
) {
    AuraPaletteSync()
    AuraHomeScreen(navController = navController, snackbarHostState = snackbarHostState)
}

@Composable
fun NovedadesScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraNovedadesScreen(navController) }
}

// ── 5. Biblioteca ─────────────────────────────────────────────────────────────────────────────────

@Composable
fun LibraryScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraLibraryScreen(navController) }
}

// ── 6. Ajustes ────────────────────────────────────────────────────────────────────────────────────

/** The settings index. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraSettingsScreen(navController, scrollBehavior)
}

// ── 7. Buscar ─────────────────────────────────────────────────────────────────────────────────────

/**
 * The Buscar TAB (history + suggestions + the input bar), not the results.
 *
 * This one was reported by the owner — "cuando toco el boton de inicio y paso al de buscar no me sale
 * personalizado" — and he was right: it had no host at all, so the tab always rendered classic. It is a
 * bottom-bar destination, i.e. one of the four most-visited screens in the app.
 */
@Composable
fun SearchScreenHost(
    navController: NavController,
    pureBlack: Boolean,
) {
    AuraPaletteSync()
    // Row 1024 (owner 2026-12-09: «la búsqueda de Aura déjamela como está»): Buscar keeps today's type.
    // Owner 2026-12-12 («en búsqueda hay mucho cristal»): Buscar's chips solid in the new design.
    AuraSearchSolidScope {
    AuraKeepTodayFace {
    AuraTvFocusScope { AuraSearchScreen(navController = navController, pureBlack = pureBlack) }
    }
    }
}

/**
 * The RESULTS screen (`search/{query}`). Separate from the tab above because they are separate classic
 * screens with separate ViewModels — gating them together would have meant one of the two silently
 * keeping the other's state.
 */
@Composable
fun SearchResultHost(
    navController: NavController,
    pureBlack: Boolean,
) {
    AuraPaletteSync()
    // 981: a search made here keeps its cover on its history row too, with the TV's rule (row 954). Same view model
    // instance as the screen's own `hiltViewModel()` (this route's back-stack entry); nothing changes on screen.
    SaveSearchHistoryCover(hiltViewModel<OnlineSearchViewModel>())
    // Row 1024: the results keep today's type, like the Buscar tab.
    // Owner 2026-12-12 («en búsqueda hay mucho cristal»): Buscar's chips solid in the new design.
    AuraSearchSolidScope {
    AuraKeepTodayFace {
    AuraTvFocusScope { AuraSearchResultScreen(navController = navController, pureBlack = pureBlack) }
    }
    }
}

// ── 8. Estadísticas ───────────────────────────────────────────────────────────────────────────────

@Composable
fun StatsScreenHost(navController: NavController, viewModel: StatsViewModel = hiltViewModel()) {
    AuraPaletteSync()
    AuraStatsScreen(navController, viewModel)
}

// ── 9. Migrar lista ───────────────────────────────────────────────────────────────────────────────

/**
 * The migration wizard and its two per-source screens. Three hosts rather than one because each is a
 * separately registered route — the source picker can be left without entering a source screen, and
 * Tidal/Apple are reachable directly from a deep link.
 */
@Composable
fun MigrationScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraMigrationScreen(navController) }
}

@Composable
fun MigrationTidalScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraMigrationTidalScreen(navController) }
}

@Composable
fun MigrationAppleScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraMigrationAppleScreen(navController) }
}

@Composable
fun MigrationAmazonScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraTvFocusScope { AuraMigrationAmazonScreen(navController) }
}

// ── 10. Auto-listas (Descargadas, Me gusta, Más escuchadas, En caché, Subidas) ─────────────────────

/**
 * ONE host covers all six auto-playlists: they are a single classic screen parameterised by the
 * `{playlist}` route argument, so "Descargados" — the one the owner asked for — comes with the other
 * five for free. Do not split this into six.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoPlaylistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraAutoPlaylistScreen(navController, scrollBehavior)
}

// ── 11. Álbum y Artista ───────────────────────────────────────────────────────────────────────────

/**
 * The two destinations the NEW player itself opens: the track title goes to `album/{albumId}` and the
 * artist line to `artist/{artistId}`. Until these hosts existed, tapping either from the redesigned
 * player dropped the user onto a classic-layout screen — the most visible seam in the beta.
 *
 * `scrollBehavior` is forwarded to both branches because both take it. The new screens accept it and
 * draw no Material `TopAppBar`, so nothing consumes it — which is parity, not a drop: `AlbumScreen`
 * and `ArtistScreen` take the same parameter and never hand it to their top bar either.
 *
 * The `viewModel` parameter stays DEFAULTED on both sides. Hoisting it into the host and passing it
 * down would keep the other skin's instance alive; leaving it defaulted lets `hiltViewModel()` resolve
 * against the same `NavBackStackEntry` the classic screen would have used.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraAlbumScreen(navController, scrollBehavior)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraArtistScreen(navController, scrollBehavior)
}

// ── 12. Listas (en caché, más escuchadas, propias, de YouTube) ─────────────────────────────────────

/**
 * The four remaining playlist destinations. They are four separate hosts, not one, because they are
 * four separate classic screens with four separate ViewModels — unlike the six auto-playlists above,
 * which really are one parameterised screen.
 *
 * Same `viewModel`-stays-defaulted rule as section 11. [TopPlaylistScreenHost] takes one only for the TV's
 * «Gestionar» route, which hands it the instance of the TV page it was opened from.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CachePlaylistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraCachePlaylistScreen(navController, scrollBehavior)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TopPlaylistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
    viewModel: TopPlaylistViewModel = hiltViewModel(),
) {
    AuraPaletteSync()
    AuraTopPlaylistScreen(navController, scrollBehavior, viewModel)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalPlaylistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraLocalPlaylistScreen(navController, scrollBehavior)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnlinePlaylistScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraOnlinePlaylistScreen(navController, scrollBehavior)
}

@Composable
fun FavoriteAlbumsScreenHost(navController: NavController) {
    AuraPaletteSync()
    AuraFavoriteAlbumsScreen(navController)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistSectionGridScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraArtistSectionGridScreen(navController)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistItemsScreenHost(
    navController: NavController,
    scrollBehavior: TopAppBarScrollBehavior,
) {
    AuraPaletteSync()
    AuraArtistItemsScreen(navController)
}
