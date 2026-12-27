

package iad1tya.echo.music.ui.screens

import android.app.Activity
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.dialog
import androidx.navigation.navArgument
import iad1tya.echo.music.constants.PureBlackKey
import iad1tya.echo.music.ui.screens.artist.ArtistAlbumsScreen
import iad1tya.echo.music.ui.screens.artist.ArtistSongsScreen
import iad1tya.echo.music.ui.screens.library.ReleaseRadarScreen
import iad1tya.echo.music.ui.screens.library.LocalSongScreen
import iad1tya.echo.music.ui.screens.settings.AboutScreen
import iad1tya.echo.music.ui.screens.settings.AccountsScreen
import iad1tya.echo.music.ui.screens.settings.FeedbackScreen
import iad1tya.echo.music.ui.screens.settings.PlaybackRescueScreen
import iad1tya.echo.music.ui.screens.settings.LogsScreen
import iad1tya.echo.music.ui.screens.settings.AppearanceSettings
import iad1tya.echo.music.ui.screens.settings.BackupAndRestore
import iad1tya.echo.music.ui.screens.settings.GlassEffectSettings
import iad1tya.echo.music.ui.screens.settings.LIQUID_GLASS_ROUTE
import iad1tya.echo.music.ui.screens.settings.ContentSettings
import iad1tya.echo.music.ui.screens.settings.UptimeScreen
import iad1tya.echo.music.ui.screens.settings.PlayerSettings
import iad1tya.echo.music.ui.screens.settings.YoutubeDecryptionSettings
import iad1tya.echo.music.ui.screens.settings.PrivacySettings
import iad1tya.echo.music.ui.screens.settings.RomanizationSettings
import iad1tya.echo.music.ui.screens.settings.StorageSettings
import iad1tya.echo.music.ui.screens.settings.ThemeScreen
import iad1tya.echo.music.ui.screens.settings.AiSettings
import iad1tya.echo.music.ui.screens.settings.integrations.ListenTogetherSettings
import iad1tya.echo.music.ui.screens.recognition.RecognitionScreen
import iad1tya.echo.music.ui.screens.recognition.RecognitionHistoryScreen
import iad1tya.echo.music.ui.screens.settings.UpdateSettings
import iad1tya.echo.music.echomusic.updater.UpdateScreen
import iad1tya.echo.music.ui.theme.rememberEffectiveDarkTheme
import iad1tya.echo.music.utils.rememberPreference
import iad1tya.echo.music.echomusic.changelog.ChangelogScreen
import iad1tya.echo.music.ui.screens.equalizer.axion.AxionEqScreen
import iad1tya.echo.music.ui.screens.ambient.AmbientModeScreen
import iad1tya.echo.music.ui.newui.AlbumScreenHost
import iad1tya.echo.music.ui.newui.AuraSettingsPaneFrame
import iad1tya.echo.music.ui.newui.ArtistScreenHost
import iad1tya.echo.music.ui.newui.AutoPlaylistScreenHost
import iad1tya.echo.music.ui.newui.CachePlaylistScreenHost
import iad1tya.echo.music.ui.newui.HomeScreenHost
import iad1tya.echo.music.ui.newui.ProvideNavSharedTransition
import iad1tya.echo.music.ui.newui.LibraryScreenHost
import iad1tya.echo.music.ui.newui.NovedadesScreenHost
import iad1tya.echo.music.ui.newui.LocalPlaylistScreenHost
import iad1tya.echo.music.ui.newui.MigrationAmazonScreenHost
import iad1tya.echo.music.ui.newui.MigrationAppleScreenHost
import iad1tya.echo.music.ui.newui.MigrationScreenHost
import iad1tya.echo.music.ui.newui.MigrationTidalScreenHost
import iad1tya.echo.music.ui.newui.OnlinePlaylistScreenHost
import iad1tya.echo.music.ui.newui.SearchResultHost
import iad1tya.echo.music.ui.newui.SearchScreenHost
import iad1tya.echo.music.ui.newui.StatsScreenHost
import iad1tya.echo.music.ui.newui.SettingsScreenHost
import iad1tya.echo.music.ui.newui.TopPlaylistScreenHost
import iad1tya.echo.music.ui.tv.TV_ARTIST_SONGS_MANAGE_ROUTE
import iad1tya.echo.music.ui.newui.tvDrawsOwnPage
import iad1tya.echo.music.ui.tv.TV_AUTO_PLAYLIST_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_CACHE_PLAYLIST_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_HISTORY_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_LIBRARY_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_LOCAL_SONGS_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_LOCAL_SONGS_SCAN_ROUTE
import iad1tya.echo.music.ui.tv.TV_PLAYLIST_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_PODCASTS_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_RECOGNITION_HISTORY_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_STATS_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TV_TOP_PLAYLIST_MANAGE_ROUTE
import iad1tya.echo.music.ui.tv.TvAccountScreen
import iad1tya.echo.music.ui.tv.TvAlbumScreen
import iad1tya.echo.music.ui.tv.TvArtistItemsScreen
import iad1tya.echo.music.ui.tv.TvArtistScreen
import iad1tya.echo.music.ui.tv.TvArtistSectionGridScreen
import iad1tya.echo.music.ui.tv.TvArtistSongsScreen
import iad1tya.echo.music.ui.tv.TvAutoPlaylistScreen
import iad1tya.echo.music.ui.tv.TvBrowseScreen
import iad1tya.echo.music.ui.tv.TvCachePlaylistScreen
import iad1tya.echo.music.ui.tv.TvFavoriteAlbumsScreen
import iad1tya.echo.music.ui.tv.TvHistoryScreen
import iad1tya.echo.music.ui.tv.TvHomeScreen
import iad1tya.echo.music.ui.tv.TvLibraryScreen
import iad1tya.echo.music.ui.tv.TvLocalPlaylistScreen
import iad1tya.echo.music.ui.tv.TvLocalSongsScreen
import iad1tya.echo.music.ui.tv.TvMoodAndGenresScreen
import iad1tya.echo.music.goHomeAlways
import iad1tya.echo.music.ui.tv.TvNovedadesScreen
import iad1tya.echo.music.ui.tv.rememberTvSignedIn
import iad1tya.echo.music.ui.tv.TvOnlinePlaylistScreen
import iad1tya.echo.music.ui.tv.TvPodcastScreen
import iad1tya.echo.music.ui.tv.TvRecognitionHistoryScreen
import iad1tya.echo.music.ui.tv.TvSearchResultScreen
import iad1tya.echo.music.ui.tv.TvScaled
import iad1tya.echo.music.ui.tv.TvSearchScreen
import iad1tya.echo.music.ui.tv.TvStatsScreen
import iad1tya.echo.music.ui.tv.TvTopPlaylistScreen
import iad1tya.echo.music.ui.tv.TvWrappedScreen
import iad1tya.echo.music.ui.utils.rememberIsTvShell

/** The search results page's route; [iad1tya.echo.music.ui.component.AuraNavHost] gives its back gesture these pop transitions. */
internal const val SEARCH_RESULTS_ROUTE = "search/{query}"

internal val searchResultsPopEnterTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> EnterTransition = {
    if (iad1tya.echo.music.utils.LeanMode.isOn()) {
        EnterTransition.None
    } else if (initialState.destination.route?.startsWith("search/") == true) {
        fadeIn(tween(250))
    } else {
        fadeIn(tween(250)) + slideInHorizontally { -it / 2 }
    }
}

internal val searchResultsPopExitTransition: AnimatedContentTransitionScope<NavBackStackEntry>.() -> ExitTransition = {
    if (iad1tya.echo.music.utils.LeanMode.isOn()) {
        ExitTransition.None
    } else {
        fadeOut(tween(200))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
fun NavGraphBuilder.navigationBuilder(
    navController: NavHostController,
    scrollBehavior: TopAppBarScrollBehavior,
    activity: Activity,
    snackbarHostState: SnackbarHostState,
    sharedTransitionScope: SharedTransitionScope,
) {
    composable(Screens.Home.route) {
        // TV shell (owner 2026-12-03, Spotify on Google TV): the TV screens of ui/tv; every other form keeps its screen.
        if (rememberIsTvShell()) {
            TvScaled { TvHomeScreen(navController) }
        } else {
            // Ronda 5: origen de la transición hero de portada de álbum — ver AuraSharedTransition.kt.
            // Row 1302: no entrance of the rows here — Inicio is the screen the app opens on.
            ProvideNavSharedTransition(sharedTransitionScope, this, stagger = false) {
                HomeScreenHost(navController = navController, snackbarHostState = snackbarHostState)
            }
        }
    }

    composable(Screens.Novedades.route) {
        // Row 1298: Novedades, Biblioteca, an artist and the two list pages take part in the cover's flight (rich motion only).
        // Row 2281: on the TV, Novedades only with the account signed in; a notice's tap or a sign-out with it open go to Inicio.
        if (rememberIsTvShell()) {
            if (rememberTvSignedIn()) {
                TvScaled { TvNovedadesScreen(navController) }
            } else {
                // Follows the current entry: a Back gesture composes this page before it is the current one.
                val current by navController.currentBackStackEntryAsState()
                LaunchedEffect(current?.id) {
                    if (current?.destination?.route == Screens.Novedades.route) navController.goHomeAlways()
                }
            }
        } else {
            ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current) { NovedadesScreenHost(navController) }
        }
    }

    composable(Screens.Search.route) {
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        // The APP's dark/light — see [rememberEffectiveDarkTheme]. AMOLED only paints black over a dark
        // app, and Aura forces the app dark.
        val useDarkTheme = rememberEffectiveDarkTheme()
        val pureBlack = remember(pureBlackEnabled, useDarkTheme) {
            pureBlackEnabled && useDarkTheme
        }
        if (rememberIsTvShell()) {
            TvScaled { TvSearchScreen(navController) }
        } else {
            SearchScreenHost(
                navController = navController,
                pureBlack = pureBlack
            )
        }
    }

    composable(Screens.Library.route) {
        if (rememberIsTvShell()) {
            TvScaled { TvLibraryScreen(navController) }
        } else {
            ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current) { LibraryScreenHost(navController) }
        }
    }

    // TV shell: «Más» of «Tu biblioteca» opens the full library (sorting, pins, editing, import, the local scan).
    composable(TV_LIBRARY_MANAGE_ROUTE) {
        LibraryScreenHost(navController)
    }

    composable(Screens.ListenTogether.route) {
        // Row 897: one TV-remote gate read for the whole screen (its panels read it for free).
        iad1tya.echo.music.ui.utils.AuraTvFocusScope { ListenTogetherScreen(navController, showTopBar = false) }
    }

    composable(
        route = "listen_together_from_topbar",
    ) {
        // Row 1136: the two-pane Ajustes opens «Escuchar juntos» here, in its right pane.
        AuraSettingsPaneFrame(navController, it) {
            // Row 897: one TV-remote gate read for the whole screen (its panels read it for free).
            iad1tya.echo.music.ui.utils.AuraTvFocusScope { ListenTogetherScreen(navController, showTopBar = true) }
        }
    }

    // "listen_together/chat" REMOVED with the SimpMusic port: the metroproto wire protocol has no
    // chat message, so the old screen talked an extension only our own clients understood.

    composable("history") {
        if (rememberIsTvShell()) TvScaled { TvHistoryScreen(navController) } else HistoryScreen(navController)
    }

    // TV shell: «Gestionar» of Historial opens its full page (search, selection and its menu).
    composable(TV_HISTORY_MANAGE_ROUTE) {
        HistoryScreen(navController)
    }

    composable("local_songs") {
        val tvPage = remember(it) { navController.tvDrawsOwnPage(it) }
        if (rememberIsTvShell() && tvPage) TvScaled { TvLocalSongsScreen(navController) } else LocalSongScreen(navController)
    }

    // Owner 2026-12-21: Local's songs folder by folder.
    composable("local_folders") {
        iad1tya.echo.music.ui.screens.library.LocalFoldersScreen(navController)
    }

    // Row 2323: Local's songs that are there more than once.
    composable("songs_twice") {
        iad1tya.echo.music.ui.screens.library.SongsTwiceScreen(navController)
    }

    // Row 2324: the lists that fill themselves, of the phone's songs («local») or of the cloud's («cloud»).
    composable(
        route = "own_auto_lists/{source}",
        arguments = listOf(navArgument("source") { type = NavType.StringType }),
    ) {
        if (rememberIsTvShell()) TvScaled { iad1tya.echo.music.ui.tv.TvAutoListsScreen(navController) }
        else iad1tya.echo.music.ui.screens.library.AutoListsScreen(navController)
    }
    composable(
        route = "own_auto_list/{source}/{id}",
        arguments = listOf(navArgument("source") { type = NavType.StringType }, navArgument("id") { type = NavType.StringType }),
    ) {
        if (rememberIsTvShell()) TvScaled { iad1tya.echo.music.ui.tv.TvAutoListScreen(navController) }
        else iad1tya.echo.music.ui.screens.library.AutoListScreen(navController)
    }

    // TV shell: «Gestionar» of Local opens its full page (search, order, the device scan and its folders).
    composable(TV_LOCAL_SONGS_MANAGE_ROUTE) {
        LocalSongScreen(navController)
    }

    // TV shell: «Escanear dispositivo» of the empty TV Local page opens the full page with its scan sheet open.
    composable(TV_LOCAL_SONGS_SCAN_ROUTE) {
        LocalSongScreen(navController, openScanSheet = true)
    }

    composable("favorite_albums") {
        if (rememberIsTvShell()) TvScaled { TvFavoriteAlbumsScreen(navController) } else iad1tya.echo.music.ui.newui.FavoriteAlbumsScreenHost(navController)
    }

    // Row 1212: Biblioteca ▸ «Nube», the songs of the folders chosen in Ajustes ▸ Nube.
    composable("cloud_library") {
        iad1tya.echo.music.ui.newui.CloudLibraryScreenHost(navController)
    }

    composable("release_radar") {
        ReleaseRadarScreen(navController)
    }

    composable("stats") {
        val tvPage = remember(it) { navController.tvDrawsOwnPage(it) }
        if (rememberIsTvShell() && tvPage) {
            TvScaled { TvStatsScreen(navController) }
        } else {
            AuraSettingsPaneFrame(navController, it) {
                StatsScreenHost(navController)
            }
        }
    }

    // TV shell: «Gestionar» of Estadísticas opens its full page (the listening summary and «Tus hábitos»), on the period
    // picked on the TV page: the StatsViewModel of the `stats` entry below (the migration wizard's pattern).
    composable(TV_STATS_MANAGE_ROUTE) {
        val statsEntry = remember(it) { runCatching { navController.getBackStackEntry("stats") }.getOrDefault(it) }
        StatsScreenHost(navController, hiltViewModel(statsEntry))
    }

    // Registry row 910: «Tu año en Aura» («2026») / «Tu mes» («2026-11»). On the TV, its own page (row 963).
    composable(
        route = "wrapped/{period}",
        arguments = listOf(navArgument("period") { type = NavType.StringType }),
    ) {
        if (rememberIsTvShell()) {
            TvScaled { TvWrappedScreen(navController) }
        } else {
            iad1tya.echo.music.ui.newui.AuraWrappedScreen(navController)
        }
    }

    composable("mood_and_genres") {
        if (rememberIsTvShell()) TvScaled { TvMoodAndGenresScreen(navController) } else MoodAndGenresScreen(navController, scrollBehavior)
    }

    composable("account") {
        if (rememberIsTvShell()) {
            TvScaled { TvAccountScreen(navController) }
        } else {
            AuraSettingsPaneFrame(navController, it) {
                AccountScreen(navController, scrollBehavior)
            }
        }
    }

    // IA hygiene (F0): "charts_screen" (ChartsScreen) de-registered — unreachable, no navigate() caller.

    composable(
        route = "browse/{browseId}",
        arguments = listOf(
            navArgument("browseId") {
                type = NavType.StringType
            }
        )
    ) {
        BrowseScreen(
            navController,
            scrollBehavior,
            it.arguments?.getString("browseId")
        )
    }

    composable(
        route = "search/{query}",
        arguments = listOf(
            navArgument("query") {
                type = NavType.StringType
            },
        ),
        // Lean mode (registry 395): no transition at all — see [AuraNavMotion].
        enterTransition = {
            if (iad1tya.echo.music.utils.LeanMode.isOn()) {
                androidx.compose.animation.EnterTransition.None
            } else {
                fadeIn(tween(250))
            }
        },
        exitTransition = {
            if (iad1tya.echo.music.utils.LeanMode.isOn()) {
                androidx.compose.animation.ExitTransition.None
            } else if (targetState.destination.route?.startsWith("search/") == true) {
                fadeOut(tween(200))
            } else {
                fadeOut(tween(200)) + slideOutHorizontally { -it / 2 }
            }
        },
        popEnterTransition = searchResultsPopEnterTransition,
        popExitTransition = searchResultsPopExitTransition,
    ) {
        // Same AMOLED expression as the Buscar tab above: PureBlackKey only paints black over a dark
        // app, and Aura forces the app dark.
        val pureBlackEnabled by rememberPreference(PureBlackKey, defaultValue = false)
        val useDarkTheme = rememberEffectiveDarkTheme()
        val pureBlack = remember(pureBlackEnabled, useDarkTheme) { pureBlackEnabled && useDarkTheme }
        if (rememberIsTvShell()) {
            TvScaled { TvSearchResultScreen(navController) }
        } else {
            SearchResultHost(navController = navController, pureBlack = pureBlack)
        }
    }

    composable(
        // Row 1039 (review 5): `asIs=true` — another version picked in «Otras versiones», opened as itself (kept in the entry).
        route = iad1tya.echo.music.ui.newui.ALBUM_ROUTE,
        arguments = listOf(
            navArgument("albumId") {
                type = NavType.StringType
            },
            navArgument("asIs") {
                type = NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) {
        // Reached from the NEW player's title, from Inicio, Biblioteca, Buscar and from every artist
        // and playlist screen.
        if (rememberIsTvShell()) {
            TvScaled { TvAlbumScreen(navController) }
        } else {
            // Ronda 5: destino de la transición hero de portada de álbum — ver AuraSharedTransition.kt.
            ProvideNavSharedTransition(sharedTransitionScope, this) {
                AlbumScreenHost(navController, scrollBehavior)
            }
        }
    }

    composable(
        route = "artist/{artistId}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
        ),
    ) {
        // Reached from the NEW player's artist line, and from the player menu's "Ir a > Artista".
        if (rememberIsTvShell()) {
            TvScaled { TvArtistScreen(navController) }
        } else {
            ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current) {
                ArtistScreenHost(navController, scrollBehavior)
            }
        }
    }

    composable(
        route = "artist/{artistId}/songs?ownLibrary={ownLibrary}&matchName={matchName}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
            // Row 965: true = opened from the online artist page's «Tu biblioteca» (liked songs only).
            navArgument("ownLibrary") {
                type = NavType.BoolType
                defaultValue = false
            },
            // Row 965: the name that section matched with (empty = the library row's name).
            navArgument("matchName") {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) { backStackEntry ->
        if (rememberIsTvShell()) {
            TvScaled {
                TvArtistSongsScreen(
                    navController = navController,
                    artistId = backStackEntry.arguments?.getString("artistId").orEmpty(),
                    ownLibrary = backStackEntry.arguments?.getBoolean("ownLibrary") == true,
                    matchName = backStackEntry.arguments?.getString("matchName").orEmpty(),
                )
            }
        } else {
            ArtistSongsScreen(navController, scrollBehavior)
        }
    }

    // TV shell: «Gestionar» of an artist's «Tu biblioteca» opens its full page (the order of the songs).
    composable(
        route = "$TV_ARTIST_SONGS_MANAGE_ROUTE/{artistId}?ownLibrary={ownLibrary}&matchName={matchName}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
            navArgument("ownLibrary") {
                type = NavType.BoolType
                defaultValue = false
            },
            navArgument("matchName") {
                type = NavType.StringType
                defaultValue = ""
            },
        ),
    ) {
        ArtistSongsScreen(navController, scrollBehavior)
    }

    composable(
        route = "artist/{artistId}/albums",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            }
        )
    ) {
        ArtistAlbumsScreen(navController, scrollBehavior)
    }

    composable(
        route = "artist/{artistId}/items?browseId={browseId}&params={params}",
        arguments = listOf(
            navArgument("artistId") {
                type = NavType.StringType
            },
            navArgument("browseId") {
                type = NavType.StringType
                nullable = true
            },
            navArgument("params") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        // A list brought from another platform too: the TV page has its Aleatorio, Descargar, Buscar and Más, waiting while it is matched.
        if (rememberIsTvShell()) {
            TvScaled { TvArtistItemsScreen(navController) }
        } else {
            iad1tya.echo.music.ui.newui.ArtistItemsScreenHost(navController, scrollBehavior)
        }
    }

    // NOT "artist/section_buffer": that collides with the "artist/{artistId}" pattern above, and
    // which one wins is decided by Navigation's best-match scoring rather than by registration
    // order — so "see all" on a section with no moreEndpoint could open ArtistScreen with
    // artistId = "section_buffer" instead of this grid. A route with no slash cannot collide.
    composable("artist_section_buffer") {
        if (rememberIsTvShell()) {
            TvScaled { TvArtistSectionGridScreen(navController) }
        } else {
            iad1tya.echo.music.ui.newui.ArtistSectionGridScreenHost(navController, scrollBehavior)
        }
    }

    composable(
        route = "online_playlist/{playlistId}?autoSave={autoSave}",
        arguments = listOf(
            navArgument("playlistId") {
                type = NavType.StringType
            },
            navArgument("autoSave") {
                type = NavType.BoolType
                defaultValue = false
            }
        ),
    ) {
        if (rememberIsTvShell()) {
            TvScaled { TvOnlinePlaylistScreen(navController) }
        } else {
            ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current) {
                OnlinePlaylistScreenHost(navController, scrollBehavior)
            }
        }
    }

    composable(
        route = "local_playlist/{playlistId}",
        arguments = listOf(
            navArgument("playlistId") {
                type = NavType.StringType
            },
        ),
    ) {
        if (rememberIsTvShell()) {
            TvScaled { TvLocalPlaylistScreen(navController) }
        } else {
            ProvideNavSharedTransition(sharedTransitionScope, this, enabled = iad1tya.echo.music.ui.newui.LocalAuraRichMotion.current) {
                LocalPlaylistScreenHost(navController, scrollBehavior)
            }
        }
    }

    // TV shell: «Gestionar» of a list opens its full page (reorder, search, sort, the cover, «Mejorar», download, «Añadir música»).
    composable(
        route = "$TV_PLAYLIST_MANAGE_ROUTE/{playlistId}",
        arguments = listOf(
            navArgument("playlistId") {
                type = NavType.StringType
            },
        ),
    ) {
        LocalPlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "auto_playlist/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
    ) {
        if (rememberIsTvShell()) TvScaled { TvAutoPlaylistScreen(navController) } else AutoPlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "cache_playlist/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
    ) {
        if (rememberIsTvShell()) TvScaled { TvCachePlaylistScreen(navController) } else CachePlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "top_playlist/{top}",
        arguments = listOf(
            navArgument("top") {
                type = NavType.StringType
            },
        ),
    ) {
        if (rememberIsTvShell()) TvScaled { TvTopPlaylistScreen(navController) } else TopPlaylistScreenHost(navController, scrollBehavior)
    }

    // TV shell: «Gestionar» of an automatic list opens its full page (sort, search, selection, the list's menu, the period of «Mi top»).
    composable(
        route = "$TV_AUTO_PLAYLIST_MANAGE_ROUTE/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
    ) {
        AutoPlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "$TV_CACHE_PLAYLIST_MANAGE_ROUTE/{playlist}",
        arguments = listOf(
            navArgument("playlist") {
                type = NavType.StringType
            },
        ),
    ) {
        CachePlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "$TV_TOP_PLAYLIST_MANAGE_ROUTE/{top}",
        arguments = listOf(
            navArgument("top") {
                type = NavType.StringType
            },
        ),
    ) {
        // The TV page below is the same list: both read one view model, so the period chosen here is the TV page's too.
        // The entry right below this one, not below the top of the stack: a page may still be above this one when it is drawn again.
        val tvPage = remember(it) {
            val stack = navController.currentBackStack.value
            stack.getOrNull(stack.indexOfFirst { entry -> entry.id == it.id } - 1)?.takeIf { below -> below.destination.route == "top_playlist/{top}" }
        }
        if (tvPage != null) TopPlaylistScreenHost(navController, scrollBehavior, hiltViewModel(tvPage)) else TopPlaylistScreenHost(navController, scrollBehavior)
    }

    composable(
        route = "youtube_browse/{browseId}?params={params}",
        arguments = listOf(
            navArgument("browseId") {
                type = NavType.StringType
                nullable = true
            },
            navArgument("params") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        // TV: one list of the TV's own shelves (the phone grid could not be scrolled with the remote, owner 2026-12-03).
        if (rememberIsTvShell()) TvScaled { TvBrowseScreen(navController) } else YouTubeBrowseScreen(navController)
    }

    composable("settings") {
        AuraSettingsPaneFrame(navController, it) {
            SettingsScreenHost(navController, scrollBehavior)
        }
    }

    composable("settings/update") {
        AuraSettingsPaneFrame(navController, it) {
            UpdateSettings(navController, scrollBehavior)
        }
    }

    // IA hygiene (F0): "settings/account" (AccountSettingsScreen) de-registered — orphan, no navigate() caller.

    composable("settings/accounts") {
        AuraSettingsPaneFrame(navController, it) {
            AccountsScreen(navController, scrollBehavior)
        }
    }

    // Registry row 813: «Revisar suscripciones», from Ajustes ▸ Cuentas ▸ YouTube.
    composable("settings/accounts/subscription_cleanup") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.SubscriptionCleanupScreen(navController, scrollBehavior)
        }
    }

    // Registry row 907: «Iniciar sesión con el móvil» (the TV shows a one-use QR) and «Iniciar sesión en la TV» (the phone sends).
    composable("settings/accounts/tv_link_receive") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.TvLinkReceiveScreen(navController, scrollBehavior)
        }
    }

    composable(
        route = "settings/accounts/tv_link_send?code={code}",
        arguments = listOf(
            navArgument("code") {
                type = NavType.StringType
                nullable = true
            },
        ),
    ) {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.TvLinkSendScreen(navController, scrollBehavior, it.arguments?.getString("code"))
        }
    }

    // Registry row 890: «Nube (OneDrive y Dropbox)», from Ajustes ▸ Cuentas y sincronización.
    composable("settings/cloud") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.CloudAccountsScreen(navController, scrollBehavior)
        }
    }

    composable("settings/lastfm") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.LastFMSettingsScreen(navController)
        }
    }

    composable("settings/appearance") {
        AuraSettingsPaneFrame(navController, it) {
            AppearanceSettings(navController, scrollBehavior, activity)
        }
    }

    composable("settings/appearance/theme") {
        AuraSettingsPaneFrame(navController, it) {
            ThemeScreen(navController)
        }
    }

    // Liquid Glass settings. FORCED GOVERNOR (owner directive 2026-08-29): the master switch inside drives
    // the shell haze source (nav bar + mini pill + global top bar).
    composable(LIQUID_GLASS_ROUTE) {
        AuraSettingsPaneFrame(navController, it) {
            GlassEffectSettings(navController, scrollBehavior)
        }
    }

    composable("settings/content") {
        AuraSettingsPaneFrame(navController, it) {
            ContentSettings(navController, scrollBehavior)
        }
    }

    composable("uptime") {
        AuraSettingsPaneFrame(navController, it) {
            UptimeScreen(navController, scrollBehavior)
        }
    }

    composable("settings/content/romanization") {
        AuraSettingsPaneFrame(navController, it) {
            RomanizationSettings(navController, scrollBehavior)
        }
    }

    // Registry 811 (owner H6a): «Ocultos», reached from Ajustes ▸ Contenido ▸ Inicio y descubrimiento.
    composable("settings/content/hidden") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.HiddenItemsScreen(navController, scrollBehavior)
        }
    }

    // Row 1684: «Mi gusto», reached from Ajustes ▸ Contenido ▸ Inicio y descubrimiento.
    composable("settings/content/my_taste") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.MyTasteScreen(navController, scrollBehavior)
        }
    }

    composable("settings/ai") {
        AuraSettingsPaneFrame(navController, it) {
            AiSettings(navController, scrollBehavior)
        }
    }

    // Registry row 906: «Tu gusto», from Ajustes ▸ Traducción de letras con IA.
    composable("settings/ai/taste") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.TasteScreen(navController, scrollBehavior)
        }
    }
    
    composable("settings/player") {
        AuraSettingsPaneFrame(navController, it) {
            PlayerSettings(navController, scrollBehavior)
        }
    }

    composable("settings/youtube_decryption") {
        AuraSettingsPaneFrame(navController, it) {
            YoutubeDecryptionSettings(navController, scrollBehavior)
        }
    }

    composable("settings/sound") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.SoundSettings(navController, scrollBehavior)
        }
    }

    composable("settings/performance") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.PerformanceSettings(navController, scrollBehavior)
        }
    }

    composable("settings/sound/autoeq") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.equalizer.autoeq.AutoEqScreen(navController)
        }
    }

    composable(
        route = "settings/storage?autoOpenExportPicker={autoOpenExportPicker}",
        arguments = listOf(
            navArgument("autoOpenExportPicker") {
                type = NavType.BoolType
                defaultValue = false
            }
        )
    ) { backStackEntry ->
        val autoOpenExportPicker =
            backStackEntry.arguments?.getBoolean("autoOpenExportPicker") ?: false
        AuraSettingsPaneFrame(navController, backStackEntry) {
            StorageSettings(
                navController = navController,
                scrollBehavior = scrollBehavior,
                autoOpenExportPicker = autoOpenExportPicker,
            )
        }
    }

    composable("settings/equalizer") {
        AuraSettingsPaneFrame(navController, it) {
            AxionEqScreen(
                onBackClick = { navController.navigateUp() },
                onAutoEqClick = { navController.navigate("settings/sound/autoeq") },
            )
        }
    }

    composable("settings/privacy") {
        AuraSettingsPaneFrame(navController, it) {
            PrivacySettings(navController, scrollBehavior)
        }
    }

    composable("settings/backup_restore") {
        AuraSettingsPaneFrame(navController, it) {
            BackupAndRestore(navController, scrollBehavior)
        }
    }

    // IA hygiene: "settings/integrations" (IntegrationScreen) removed — its Column body was empty, so the
    // screen only ever drew a top bar over nothing. No navigate() caller either.
    // Note: the live sub-route "settings/integrations/listen_together" below is unaffected and stays registered.

    composable(
        route = "settings/spotify_import?onboarding={onboarding}&link={link}",
        arguments = listOf(
            navArgument("onboarding") { type = NavType.BoolType; defaultValue = false },
            navArgument("link") { type = NavType.StringType; nullable = true; defaultValue = null },
        ),
    ) { backStackEntry ->
        // Owner 2026-12-02: opened from Ajustes it shows in the right pane; its welcome mode keeps its own screen (the frame
        // checks the «onboarding» argument).
        AuraSettingsPaneFrame(navController, backStackEntry) {
            SpotifyImportScreen(
                navController,
                onboarding = backStackEntry.arguments?.getBoolean("onboarding") ?: false,
                initialLink = backStackEntry.arguments?.getString("link"),
            )
        }
    }

    // Playlist migration (Tidal / Deezer / archivo / Apple → YouTube Music). Entry point lives in the
    // Library "Importar" menu, next to the Spotify/YouTube import options.
    composable("migration") {
        AuraSettingsPaneFrame(navController, it) {
            MigrationScreenHost(navController)
        }
    }

    composable("migration/tidal") {
        AuraSettingsPaneFrame(navController, it) {
            MigrationTidalScreenHost(navController)
        }
    }

    composable("migration/apple") {
        AuraSettingsPaneFrame(navController, it) {
            MigrationAppleScreenHost(navController)
        }
    }

    composable("migration/amazon") {
        AuraSettingsPaneFrame(navController, it) {
            MigrationAmazonScreenHost(navController)
        }
    }

    composable(
        route = "settings/ytm_sync?onboarding={onboarding}",
        arguments = listOf(navArgument("onboarding") { type = NavType.BoolType; defaultValue = false }),
    ) { backStackEntry ->
        AuraSettingsPaneFrame(navController, backStackEntry) {
            iad1tya.echo.music.ui.screens.settings.YtmSyncScreen(
                navController,
                scrollBehavior,
                onboarding = backStackEntry.arguments?.getBoolean("onboarding") ?: false,
            )
        }
    }

    composable(route = "settings/integrations/listen_together") {
        AuraSettingsPaneFrame(navController, it) {
            ListenTogetherSettings(navController, scrollBehavior)
        }
    }

    composable(route = "settings/device_sync") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.integrations.DeviceSyncSettings(navController, scrollBehavior)
        }
    }

    composable(route = "settings/device_sync/held") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.integrations.HeldRemovalsScreen(navController, scrollBehavior)
        }
    }

    composable(route = "settings/aura_services") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.ui.screens.settings.integrations.AuraServicesSettings(navController, scrollBehavior)
        }
    }

    composable("settings/about") {
        AuraSettingsPaneFrame(navController, it) {
            AboutScreen(navController, scrollBehavior)
        }
    }

    composable("settings/feedback") {
        AuraSettingsPaneFrame(navController, it) {
            FeedbackScreen(navController, scrollBehavior)
        }
    }

    composable("settings/playback_rescue") {
        AuraSettingsPaneFrame(navController, it) {
            PlaybackRescueScreen(navController, scrollBehavior)
        }
    }

    composable("settings/terms") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.legal.TermsScreen(navController, scrollBehavior)
        }
    }

    composable("settings/privacy_policy") {
        AuraSettingsPaneFrame(navController, it) {
            iad1tya.echo.music.legal.PrivacyPolicyScreen(navController, scrollBehavior)
        }
    }

    composable("settings/logs") {
        AuraSettingsPaneFrame(navController, it) {
            LogsScreen(navController, scrollBehavior)
        }
    }

    composable("update") {
        AuraSettingsPaneFrame(navController, it) {
            UpdateScreen(navController)
        }
    }

    composable("login") {
        // Own plain window (YouTubeLoginActivity) — the in-app login page rendered blank on the owner's Galaxy.
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) {
            // Guest mode: never signed in (the WebView's cookies are the owner's), from whichever screen this was opened.
            if (iad1tya.echo.music.utils.GuestProfile.active) {
                android.widget.Toast.makeText(context, context.getString(iad1tya.echo.music.R.string.guest_not_available), android.widget.Toast.LENGTH_SHORT).show()
            } else {
                context.startActivity(
                    android.content.Intent(context, iad1tya.echo.music.ui.screens.YouTubeLoginActivity::class.java),
                )
            }
            navController.navigateUp()
        }
    }

    // Spotify login — full-screen structural clone of the Google login (2026-09-04: the
    // ModalBottomSheet variant never rendered on the owner's S26 Ultra — see the header
    // of SpotifyLoginScreen.kt and registry row 207/209).
    composable("spotify_login") {
        // The login runs in its own plain window (SpotifyLoginActivity): inside the app window the page
        // loaded but was never seen on the owner's Galaxy. This route only opens it and steps back.
        val context = androidx.compose.ui.platform.LocalContext.current
        androidx.compose.runtime.LaunchedEffect(Unit) {
            context.startActivity(
                android.content.Intent(context, iad1tya.echo.music.spotify.SpotifyLoginActivity::class.java),
            )
            navController.navigateUp()
        }
    }

    composable("onboarding_artists") {
        AuraSettingsPaneFrame(navController, it) {
            OnboardingArtistsScreen(navController)
        }
    }

    composable("onboarding_genres") {
        AuraSettingsPaneFrame(navController, it) {
            OnboardingGenresScreen(navController)
        }
    }

    // Registry row 871: the new welcome's «Conecta tu música» and «Listo» (after the licence).
    composable(iad1tya.echo.music.ui.screens.welcome.WELCOME_CONNECT_ROUTE) {
        iad1tya.echo.music.ui.screens.welcome.WelcomeConnectScreen(navController)
    }

    composable(iad1tya.echo.music.ui.screens.welcome.WELCOME_DONE_ROUTE) {
        iad1tya.echo.music.ui.screens.welcome.WelcomeDoneScreen(navController)
    }

    composable(
        "podcasts?feedUrl={feedUrl}",
        arguments = listOf(
            androidx.navigation.navArgument("feedUrl") {
                type = androidx.navigation.NavType.StringType
                nullable = true
                defaultValue = null
            },
        ),
    ) {
        if (rememberIsTvShell()) TvScaled { TvPodcastScreen(navController) } else PodcastScreen(navController)
    }

    composable(route = "live_radio") {
        LiveRadioScreen(navController)
    }

    // TV shell: «Buscar» of Podcasts opens its full page (the search and the region of the charts).
    composable(TV_PODCASTS_MANAGE_ROUTE) {
        PodcastScreen(navController)
    }

    composable(
        "recognition?autoStart={autoStart}",
        arguments = listOf(
            androidx.navigation.navArgument("autoStart") {
                type = androidx.navigation.NavType.BoolType
                defaultValue = false
            },
        ),
    ) { backStackEntry ->
        RecognitionScreen(
            navController,
            autoStart = backStackEntry.arguments?.getBoolean("autoStart") == true,
        )
    }

    composable("recognition_history") {
        if (rememberIsTvShell()) TvScaled { TvRecognitionHistoryScreen(navController) } else RecognitionHistoryScreen(navController)
    }

    // TV shell: «Gestionar» of the recognition history opens its full page (search, clear all).
    composable(TV_RECOGNITION_HISTORY_MANAGE_ROUTE) {
        RecognitionHistoryScreen(navController)
    }
    composable("settings/changelog") {
        AuraSettingsPaneFrame(navController, it) {
            ChangelogScreen(navController,scrollBehavior)
        }
    }
    // IA hygiene: "settings/commits" (CommitScreen) removed — it had no navigate() caller AND it fetched
    // the commit list of the UPSTREAM repo (github.com/EchoMusicApp/Echo-Music), an Aura branding leak.
    // The live, Aura-owned equivalent is "settings/changelog" (ChangelogScreen) above.

    // 0.6.92 Modo Ambiente — full-screen, landscape, lean-back now-playing view.
    composable("ambient_mode") {
        AmbientModeScreen(navController)
    }
}
