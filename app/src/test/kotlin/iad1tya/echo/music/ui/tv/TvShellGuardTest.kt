package iad1tya.echo.music.ui.tv

import iad1tya.echo.music.license.LicenseLogic
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-03: «la que está ahorita en modo TV elimínala y reconstrúyela al estilo de Spotify de Google TV». The TV shell
 * (ui/tv): a top bar with five destinations, the now-playing chip, the Aura menu behind the avatar and «Suscripción Pro» in
 * demo mode; the TV screens (Inicio, Buscar, Novedades, Tu biblioteca, artista, álbum / lista) and a full-screen player — only
 * on the TV form, every function the old TV UI reached still reachable («ocultar también es perder»), nothing per frame.
 */
class TvShellGuardTest {

    // ── Pure ────────────────────────────────────────────────────────────────────────────────────────────────────────

    @Test
    fun `a tab is lit on its route and below it, never on a prefix of another word`() {
        assertTrue(tvTabSelected("library", "library"))
        assertTrue(tvTabSelected("library/x", "library"))
        assertFalse(tvTabSelected("library_manage", "library"))
        assertFalse(tvTabSelected(null, "home"))
        assertFalse(tvTabSelected("search/{query}", "search_input"))
    }

    @Test
    fun `the Pro pill shows only in demo mode of a subscription build`() {
        for (state in LicenseLogic.AppState.entries) {
            assertEquals("$state", state == LicenseLogic.AppState.DEMO, tvShowsProPill(true, state))
            assertFalse("no subscription build, no pill", tvShowsProPill(false, state))
        }
        assertFalse(tvShowsProPill(true, null))
    }

    @Test
    fun `the remaining time and the bar never go negative or past the end`() {
        assertEquals(0L, tvRemainingMs(5_000L, 0L))
        assertEquals(3_000L, tvRemainingMs(7_000L, 10_000L))
        assertEquals(0L, tvRemainingMs(12_000L, 10_000L))
        assertEquals(10_000L, tvRemainingMs(-1L, 10_000L))
        assertEquals(0f, tvProgressFraction(5L, 0L))
        assertEquals(0.5f, tvProgressFraction(5L, 10L))
        assertEquals(1f, tvProgressFraction(20L, 10L))
    }

    @Test
    fun `a card subtitle is kind and detail, or just the kind`() {
        assertEquals("Playlist • Aura", tvSubtitle("Playlist", "Aura"))
        assertEquals("Álbum", tvSubtitle("Álbum", null))
        assertEquals("Álbum", tvSubtitle("Álbum", "  "))
    }

    @Test
    fun `the library doors follow the hub toggles and keep every route of the Aura library`() {
        val labels = mapOf("liked" to "L")
        val all = tvLibraryShortcuts(true, true, true, true, true, true, "50", labels).map { it.route }
        assertEquals(
            listOf(
                "auto_playlist/liked", "auto_playlist/exported", "auto_playlist/exported_videos", "top_playlist/50",
                "auto_playlist/downloaded", "cache_playlist/cached", "favorite_albums", "podcasts", "local_songs", "history", "stats",
            ),
            all,
        )
        val none = tvLibraryShortcuts(false, false, false, false, false, false, "25", labels).map { it.route }
        assertEquals(listOf("favorite_albums", "podcasts", "local_songs", "history", "stats"), none)
        // Every route is one the Aura library opens (UI_INVENTORY §17.1.2) or the old header actions opened.
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        for (route in listOf("auto_playlist/liked", "auto_playlist/exported", "auto_playlist/exported_videos", "auto_playlist/downloaded", "cache_playlist/cached", "favorite_albums", "podcasts")) {
            assertTrue(route, tabs.contains("navController.navigate(\"$route\")"))
        }
    }

    @Test
    fun `the backdrop waits before following the focus`() {
        assertEquals(150L, TV_BACKDROP_DEBOUNCE_MS)
        for (screen in listOf("ui/tv/TvHomeScreen.kt", "ui/tv/TvNovedadesScreen.kt")) {
            val src = main(screen)
            assertTrue(screen, src.contains("val heroTile = rememberTvDebounced(focusedTile)"))
            assertTrue(screen, src.contains("TvBackdrop(url = heroTile?.artworkUrl"))
        }
    }

    // ── Wiring, from the source (no Android SDK here) ───────────────────────────────────────────────────────────────

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private val tvFiles: List<File> by lazy {
        File(root, "app/src/main/kotlin/com/music/echo/ui/tv").listFiles().orEmpty().filter { it.extension == "kt" }
    }

    @Test
    fun `only the TV form reaches the TV screens`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        for (screen in listOf(
            "TvHomeScreen(navController)", "TvNovedadesScreen(navController)", "TvSearchScreen(navController)",
            "TvLibraryScreen(navController)", "TvSearchResultScreen(navController)", "TvAlbumScreen(navController)",
            "TvArtistScreen(navController)", "TvOnlinePlaylistScreen(navController)",
        )) {
            val at = nav.indexOf(screen)
            assertTrue(screen, at > 0)
            assertTrue("$screen sin la puerta de la TV", nav.substring(maxOf(0, at - 120), at).contains("rememberIsTvShell()"))
        }
        // Every other form keeps its screen on the same route (the else branch).
        for (host in listOf("HomeScreenHost(", "NovedadesScreenHost(", "SearchScreenHost(", "LibraryScreenHost(", "SearchResultHost(",
            "AlbumScreenHost(", "ArtistScreenHost(", "OnlinePlaylistScreenHost(")) {
            assertTrue(host, nav.contains(host))
        }
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("if (tvShell) {\n                                    TvShellChrome("))
        // The shell form is the one existing decision (row 895), never a new detection.
        val ui = main("ui/utils/DeviceFormUi.kt")
        assertTrue(ui.contains("LocalDeviceForm.current?.let { DeviceFormResolution.usesTvShell(it.form) } ?: false"))
        for (f in tvFiles) {
            val src = f.readText()
            assertFalse("${f.name} detects the device by itself", src.contains("DeviceForm.isTelevision") || src.contains("isTvOrCar("))
        }
    }

    @Test
    fun `nothing in the TV shell blurs, samples glass or animates forever`() {
        for (f in tvFiles) {
            val src = f.readText()
            for (banned in listOf(".blur(", "hazeChild", "hazeSource", "liquidGlass", "rememberInfiniteTransition", "withFrameNanos")) {
                assertFalse("${f.name}: $banned", src.contains(banned))
            }
        }
        // The player's position ticks by time, only while the player is up, playing and on screen; every second in «Modo alto
        // rendimiento», as the Aura player (row 334). Only the progress bar reads it (providers), never the player's body.
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("val highPerfMode by rememberPreference(HighPerformanceModeKey, false)"))
        assertTrue(player.contains("LaunchedEffect(isPlaying, isCasting, highPerfMode, appInForeground) {"))
        assertTrue(player.contains("if (!isCasting && isPlaying && appInForeground) {"))
        assertTrue(player.contains("delay(if (highPerfMode) 1000L else 500L)"))
        assertTrue(player.contains("positionMs = positionProvider,") && player.contains("durationMs = durationProvider,"))
        assertTrue(player.contains("    positionMs: () -> Long,\n    durationMs: () -> Long,"))
        assertFalse("no position read in the player's body", player.contains("var position by") || player.contains("positionMs = position,"))
        // The level glyph of the chip is static.
        assertTrue(main("ui/tv/TvShell.kt").contains("Static on purpose"))
    }

    @Test
    fun `the TV player keeps the phone player's effects and doors`() {
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue("automix top-up", player.contains("playerConnection.service.addNextUnheardAutomix()"))
        assertTrue(player.contains("playerConnection.setPlayerSheetExpanded(state.isExpanded)"))
        assertTrue(player.contains("KeepScreenOnWhilePlayerExpandedEffect("))
        assertTrue(player.contains("view.keepScreenOn = videoMode && isPlaying"))
        // Letra, Cola, Vídeo, Información and the merged menu (everything else of the phone player).
        assertTrue(player.contains("InlineLyricsView("))
        assertTrue(player.contains("QueueHost("))
        assertTrue(player.contains("playerConnection.toggleVideoMode()"))
        assertTrue(player.contains("PlayerVideoSurface("))
        assertTrue(player.contains("bottomSheetPageState.show { ShowMediaInfo(meta.id) }"))
        assertTrue(player.contains("PlayerMenuHost("))
        // The same transport branches as the phone: guest mute, cast / remote device, restart when ended.
        assertTrue(player.contains("isGuest -> playerConnection.toggleMute()"))
        assertTrue(player.contains("playbackState == Player.STATE_ENDED ->"))
        assertTrue(player.contains("rememberShuffleMemoryPrompt("))
        // The phone player's TV-only «Pantalla» went with the old TV UI.
        val aura = main("ui/newui/AuraPlayer.kt")
        assertFalse(aura.contains("rememberIsTvShell()"))
        assertFalse(aura.contains("PLR_SCREEN_CYCLE"))
        assertFalse(File(root, "app/src/main/kotlin/com/music/echo/ui/newui/AuraScreenMode.kt").exists())
    }

    @Test
    fun `the avatar menu keeps what the rail and the header actions offered`() {
        val shell = main("ui/tv/TvShell.kt")
        for (tap in listOf("TV_MENU_SETTINGS", "TV_MENU_ACCOUNT", "TV_MENU_HISTORY", "TV_MENU_RECOGNITION", "TV_MENU_OFFLINE")) {
            assertTrue(tap, shell.contains("ActionLog.tap(ActionId.$tap)"))
        }
        val activity = main("MainActivity.kt")
        assertTrue("one offline toggle for both", activity.contains("onOfflineToggle = toggleOfflineMode,"))
        assertEquals(2, Regex("""onOfflineToggle = toggleOfflineMode,""").findAll(activity).count())
        // The account sheet is the phone's (sign-in, sync, Ajustes, Acerca de).
        assertTrue(activity.contains("SettingDialoge("))
    }

    @Test
    fun `the Pro pill only reads the licence and opens the existing subscription screen`() {
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("tvShowsProPill(BuildConfig.REQUIRE_SUBSCRIPTION, LicenseManager.lastResolvedState(context))"))
        assertTrue(shell.contains("SubscriptionEntryScreen("))
        val licenceCalls = Regex("""LicenseManager\.([a-zA-Z]+)\(""").findAll(shell).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("lastResolvedState"), licenceCalls)
    }

    @Test
    fun `the TV pages reuse the Aura pages' actions instead of copying them`() {
        val tv = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(tv.contains("rememberAuraAlbumShuffle(album, playlistId)"))
        assertTrue(tv.contains("auraToggleAlbumSaved(album, database, scope, context)"))
        assertTrue(tv.contains("rememberAuraOnlinePlaylistShuffle("))
        assertTrue(tv.contains("auraToggleOnlinePlaylistSaved(context, database, scope, current, allSongs, dbPlaylist)"))
        val album = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(album.contains("val onShuffleClick = rememberAuraAlbumShuffle(album, playlistId)"))
        assertTrue(album.contains("onToggleSave = { auraToggleAlbumSaved(album, database, coroutineScope, context) },"))
        val online = main("ui/newui/AuraOnlinePlaylistScreen.kt")
        assertTrue(online.contains("auraToggleOnlinePlaylistSaved(context, database, coroutineScope, playlist, songs, dbPlaylist)"))
        assertTrue(online.contains("val onShuffleClick = rememberAuraOnlinePlaylistShuffle("))
        // Inicio: the same feed builder and «already shown» rule as the Aura Inicio.
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("buildAuraHomeFeed("))
        // Novedades: seen when on screen, and the visit ends off the back stack (row 675).
        val nov = main("ui/tv/TvNovedadesScreen.kt")
        assertTrue(nov.contains("SeenWhenVisible(album.id, viewModel::markReleaseShown)"))
        assertTrue(nov.contains("viewModel.endRadarVisit()"))
        // Library «Gestionar»: the full Aura library on its own route.
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(nav.contains("composable(TV_LIBRARY_MANAGE_ROUTE) {\n        LibraryScreenHost(navController)"))
    }

    @Test
    fun `the remote can always see where it is and get back`() {
        val components = main("ui/tv/TvComponents.kt")
        assertTrue("cards: outline + pop", components.contains("TvColors.FocusOutline") && components.contains(".tvFocusScale(focused)"))
        assertTrue("shelves keep their place", components.contains(".focusRestorer()"))
        val memory = main("ui/tv/TvFocusMemory.kt")
        assertTrue("Back lands on the card left", memory.contains("rememberSaveable("))
        assertTrue(memory.contains("const val TV_FOCUS_RESTORE_ATTEMPTS = 20"))
        for (screen in listOf("TvHomeScreen.kt", "TvSearchScreens.kt", "TvLibraryScreen.kt", "TvArtistScreen.kt", "TvCollectionScreens.kt", "TvNovedadesScreen.kt")) {
            assertTrue(screen, main("ui/tv/$screen").contains("memory.RestoreFocus(ready ="))
        }
        // The player opens on play/pause; Up leaves it for the top bar; the screens under it never take the remote.
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("modifier = Modifier.focusRequester(playerFocus),"))
        assertTrue(player.contains("if (requestedFocusDirection == FocusDirection.Up) {"))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("if (!sheet.isCollapsed && !sheet.isDismissed) cancelFocusChange()"))
        assertTrue(shell.contains("if (playerOpen && requestedFocusDirection == FocusDirection.Down) {"))
    }
}
