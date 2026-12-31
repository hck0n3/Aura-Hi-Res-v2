package iad1tya.echo.music.ui.tv

import com.music.innertube.models.AlbumItem
import com.music.innertube.models.Artist
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.SongItem
import com.music.innertube.pages.SearchSummary
import iad1tya.echo.music.license.LicenseLogic
import iad1tya.echo.music.ui.screens.Screens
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
        val all = tvLibraryShortcuts(true, true, true, true, true, "50", labels).map { it.route }
        assertEquals(
            listOf(
                "auto_playlist/liked", "auto_playlist/downloaded", "top_playlist/50", "favorite_albums", "podcasts",
                "auto_playlist/exported", "auto_playlist/exported_videos", "local_songs", "history", "stats",
            ),
            all,
        )
        val none = tvLibraryShortcuts(false, false, false, false, false, "25", labels).map { it.route }
        assertEquals(listOf("favorite_albums", "podcasts", "local_songs", "history", "stats"), none)
        // Every route is one the Aura library opens (UI_INVENTORY §17.1.2) or the old header actions opened.
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        for (route in listOf("auto_playlist/liked", "auto_playlist/exported", "auto_playlist/exported_videos", "auto_playlist/downloaded", "favorite_albums", "podcasts")) {
            assertTrue(route, tabs.contains("navController.navigate(\"$route\")"))
        }
    }

    @Test
    fun `the top bar's zones never overlap, the tabs centred when there is room`() {
        val gap = 12
        // A 960 dp TV at density 2: 1728 px between the 48 dp edges; tabs ~1134 px; the avatar 92 px, «Suscripción Pro» + avatar ~404.
        for (width in listOf(1728, 2400, 3456)) for (tabs in listOf(900, 1134, 1300)) for (right in listOf(92, 404)) {
            if (tabs + right + 2 * gap > width) continue
            for (chipWanted in listOf(0, 120, 600)) {
                val chip = minOf(chipWanted, tvTopBarChipMaxWidth(width, tabs, right, gap, cap = 600))
                // Owner 2026-12-24 (row 2260): the chip at the top left, as in Spotify on TV; the tabs between it and the right zone.
                val x = tvTopBarTabsX(width, tabs, chip, width - right, gap)
                assertTrue("tabs after the chip ($width/$tabs/$right/$chip)", x >= chip + gap)
                assertTrue("tabs before the right zone ($width/$tabs/$right/$chip)", x + tabs + gap <= width - right)
            }
        }
        // Room on both sides: exactly centred.
        assertEquals((3456 - 1134) / 2, tvTopBarTabsX(3456, 1134, 200, 3456 - 92, 12))
        assertEquals(0, tvTopBarChipMaxWidth(1000, 900, 200, 12, cap = 600))
        assertEquals(600, tvTopBarChipMaxWidth(3456, 1134, 92, 12, cap = 600))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("val chipMax = tvTopBarChipMaxWidth(width, tabs.width, right.width, gap, TvNowPlayingChipMaxWidth.roundToPx())"))
        assertTrue(shell.contains("val tabsX = tvTopBarTabsX(width, tabs.width, chip.width, width - right.width, gap)"))
        assertTrue(shell.contains("right.placeRelative(width - right.width, (height - right.height) / 2)"))
        // Row 2260 (owner 2026-12-24, «del mismo lado que lo tiene Spotify») replaces row 1008: the chip at the left edge.
        assertTrue(shell.contains("chip.placeRelative(0, (height - chip.height) / 2)"))
        assertTrue(
            shell.contains(
                "Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.graphicsLayer { alpha = chromeAlpha.value }) {\n" +
                    "                    TvNowPlayingChip(onClick = onNowPlayingClick)",
            ),
        )
        assertFalse("no zone laid over another any more", shell.contains("Modifier.align(Alignment.Center)"))
    }

    @Test
    fun `the TV pages fade, the phone keeps sliding in the order of its bar`() {
        // Since the TV got Spotify's page motion (TvMotion.kt) the TV never reaches the slide: in each of the four transitions
        // the two-pane Ajustes swap comes first (row 873), then `tvShell` takes TvNavMotion, and only the phone falls through to
        // AuraNavMotion's direction. So the TV bar's order (tvTabTransitionOrder(true, …)) is computed but read by no TV
        // transition, and asserting its directions guarded nothing (review 2026-12-03); what is live is asserted here.
        val phone = Screens.NewUiMainScreens
        assertEquals("the phone slides in the order of its own bar", phone, tvTabTransitionOrder(false, phone))
        val activity = main("MainActivity.kt")
        assertTrue(activity.contains("val tabTransitionOrder = tvTabTransitionOrder(tvShell, navigationItems)"))
        assertEquals("the four transitions, from and to", 8, Regex("""tabTransitionOrder\.indexOfFirst \{""").findAll(activity).count())
        assertFalse(activity.contains("navigationItems.indexOfFirst {"))
        for (slot in listOf("enterTransition", "exitTransition", "popEnterTransition", "popExitTransition")) {
            val body = Regex("""\b$slot = \{(.*?)\n {36}\}""", RegexOption.DOT_MATCHES_ALL).find(activity)?.groupValues?.get(1)
                ?: error("$slot not found in MainActivity.kt")
            val tv = body.indexOf("} else if (tvShell) {")
            assertTrue("$slot: the two-pane swap before the TV branch", body.indexOf("auraSettingsInstantSwap(") in 0 until tv)
            assertTrue("$slot: the TV takes TvNavMotion", tv >= 0 && body.indexOf("TvNavMotion.", tv) > tv)
            assertTrue("$slot: the slide only after the TV branch", body.indexOf("} else AuraNavMotion.") > body.indexOf("TvNavMotion.", tv))
        }
    }

    @Test
    fun `the backdrop waits before following the focus`() {
        assertEquals(150L, TV_BACKDROP_DEBOUNCE_MS)
        val novedades = main("ui/tv/TvNovedadesScreen.kt")
        assertTrue(novedades.contains("val heroTile = rememberTvDebounced(focusedTile)"))
        assertTrue(novedades.contains("val art = rememberTvSongTile(heroTile)?.artworkUrl"))
        // Row 2262: Inicio paints the rested card's artwork once it has loaded (TvHomeBackdropGuardTest).
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("val focused = rememberTvSongTile(rememberTvDebounced(focus.value))?.backdropArt()"))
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
            "TvArtistScreen(navController)", "TvOnlinePlaylistScreen(navController)", "TvArtistItemsScreen(navController)",
            "TvArtistSectionGridScreen(navController)",
            // 956: the lists that still drew the phone page on the TV.
            "TvLocalPlaylistScreen(navController)", "TvFavoriteAlbumsScreen(navController)", "TvArtistSongsScreen(",
            // «Tu año en Aura» (row 963).
            "TvWrappedScreen(navController)",
        )) {
            val at = nav.indexOf(screen)
            assertTrue(screen, at > 0)
            assertTrue("$screen sin la puerta de la TV", nav.substring(maxOf(0, at - 120), at).contains("rememberIsTvShell()"))
        }
        // Every other form keeps its screen on the same route (the else branch).
        for (host in listOf("HomeScreenHost(", "NovedadesScreenHost(", "SearchScreenHost(", "LibraryScreenHost(", "SearchResultHost(",
            "AlbumScreenHost(", "ArtistScreenHost(", "OnlinePlaylistScreenHost(", "ArtistItemsScreenHost(", "ArtistSectionGridScreenHost(",
            "LocalPlaylistScreenHost(", "FavoriteAlbumsScreenHost(navController)", "ArtistSongsScreen(navController, scrollBehavior)",
            "AuraWrappedScreen(navController)")) {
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
        // The level bars of the chip move (owner 2026-12-03: «el mini reproductor de arriba se anima mientras reproduce y en Aura
        // no»), only while music plays and the app is on screen, read in the draw phase.
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("animate = isPlaying && appInForeground,"))
        assertTrue(shell.contains("LaunchedEffect(animate) {"))
        // The TV guide's pattern: a phase ticked every 160 ms, drawn in drawBehind; paused, the resting heights.
        assertTrue(shell.contains(".drawBehind {") && shell.contains("val h = size.height * tvLevelBarHeight(i, step, animate)"))
        assertTrue(shell.contains("delay(TV_LEVEL_BAR_TICK_MS)"))
        assertEquals(TV_LEVEL_BAR_REST[1], tvLevelBarHeight(1, 7, playing = false))
        assertTrue((0..20).map { tvLevelBarHeight(0, it, playing = true) }.toSet().size > 1)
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

    /** Row 2281 (owner 2026-12-24, on the card «¿cuándo debe aparecer Novedades?»): «Solo con sesión iniciada». */
    @Test
    fun `Novedades is on the TV only with the account signed in`() {
        val all = listOf(Screens.Home, Screens.Search, Screens.Novedades, Screens.Library)
        assertEquals(all, tvTopBarTabs(signedIn = true))
        assertEquals(all - Screens.Novedades, tvTopBarTabs(signedIn = false))
        val shell = main("ui/tv/TvShell.kt")
        assertTrue(shell.contains("val shownTabs = remember(signedIn) { tvTopBarTabs(signedIn) }") && shell.contains("shownTabs.forEach { screen ->"))
        assertFalse(shell.contains("TvTopBarTabs.forEach"))
        assertTrue("a tab keeps its focus and state when Novedades comes or goes", shell.substringAfter("shownTabs.forEach { screen ->").substringBefore("TvTopBarTab(").contains("key(screen.route) {"))
        // A notice's tap, or signing out with it open, never leaves the remote on a screen without its tab.
        val nav = main("ui/screens/NavigationBuilder.kt").substringAfter("composable(Screens.Novedades.route) {").substringBefore("composable(Screens.Search.route)")
        assertTrue(nav.contains("if (rememberTvSignedIn()) {\n                TvScaled { TvNovedadesScreen(navController) }"))
        assertTrue(nav.contains("navController.goHomeAlways()"))
        assertTrue("the phone keeps its tab whoever is signed in", nav.contains("NovedadesScreenHost(navController)"))
    }

    @Test
    fun `the avatar menu keeps what the rail and the header actions offered`() {
        val shell = main("ui/tv/TvShell.kt")
        for (tap in listOf("TV_MENU_SETTINGS", "TV_MENU_ACCOUNT", "TV_MENU_HISTORY", "TV_MENU_RECOGNITION", "TV_MENU_OFFLINE", "TV_MENU_TOGETHER")) {
            assertTrue(tap, shell.contains("ActionLog.tap(ActionId.$tap)"))
        }
        // «Juntos» (owner 2026-12-03: out of the top bar, never lost): the bar's own tab handling, from the menu.
        assertFalse(main("ui/tv/TvDesign.kt").substringAfter("internal val TvTopBarTabs").substringBefore(")").contains("ListenTogether"))
        assertTrue(shell.contains("onTabClick(Screens.ListenTogether, tvTabSelected(currentRoute, Screens.ListenTogether.route))"))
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
        // What the Aura pages show and the TV used to leave out («ocultar también es perder»), through the same functions.
        val artist = main("ui/tv/TvArtistScreen.kt")
        val auraArtist = main("ui/newui/AuraArtistScreen.kt")
        for (call in listOf("auraArtistOnlineSections(", "artistAbout(artistPage, fallbackBio)", "auraArtistOpenSectionAll(", "auraArtistOpenThisIs(")) {
            assertTrue(call, artist.contains(call))
            assertTrue("Aura: $call", auraArtist.contains(call))
        }
        assertTrue(artist.contains("viewModel.loadLatestReleaseDates(name)") && artist.contains("artistBioSourceRes("))
        // Row 1205 (owner 2026-12-14, «Los álbumes tiene información genérica»): no made-up sentence; the card only with a real text.
        assertFalse(tv.contains("albumStaticDescription("))
        assertTrue(tv.contains("if (aboutText != null) item(key = \"about\") {"))
        val home = main("ui/tv/TvHomeScreen.kt")
        assertTrue(home.contains("auraPlayAllSongs(playerConnection, title, songs)") && home.contains("auraPlayAllYtSongs(playerConnection, title, items)"))
        assertEquals("the four YouTube shelves with «Reproducir todo»", 4, Regex("""playAllYt\(""").findAll(home).count())
        // Row 1001 (owner 2026-12-06): the AI list's shelf (and its «Reproducir todo») left Inicio; the list page keeps its own.
        // Rows 1679/1680 (owner 2026-12-18): the named day mix and the two time-capsule shelves bring their own «Reproducir todo».
        assertEquals("the Aura Inicio's ten «Reproducir todo»", 10, Regex("""onPlayAll = """).findAll(main("ui/newui/AuraHomeScreen.kt")).count())
        assertTrue(nov.contains("novedadesPlayRelease(featured, scope, context, playerConnection)"))
        assertTrue(main("ui/newui/AuraNovedadesScreen.kt").contains("novedadesPlayRelease(album, scope, context, playerConnection)"))
    }

    @Test
    fun `the left column of the album, list and artist fits a 960 dp TV, the big play first`() {
        val col = main("ui/tv/TvCollectionScreens.kt")
        assertTrue(col.contains("FlowRow(") && col.contains("actions()"))
        assertTrue("the cover gives way, the play never", col.contains("BoxWithConstraints(Modifier.weight(1f, fill = false)) {"))
        for (screen in listOf(
            "internal fun TvAlbumScreen(", "internal fun TvOnlinePlaylistScreen(", "internal fun TvLocalPlaylistScreen(",
            "private fun TvSongListPage(",
        )) {
            assertTrue(screen, col.contains(screen))
            val actions = col.substringAfter(screen).substringAfter("actions = {").substringBefore("content = {")
            assertTrue("$screen: the play first", actions.indexOf("TvPlayButton(") in 0 until actions.indexOf("TvCircleButton("))
            assertTrue(actions.contains("modifier = Modifier.focusRequester(memory.fallback),"))
        }
        val artist = main("ui/tv/TvArtistScreen.kt")
        val buttons = artist.substringAfter("FlowRow(").substringBefore("if (artistPageLibrarySongs.isNotEmpty() && !ownFiles) {")
        assertTrue("the play first", buttons.indexOf("TvPlayButton(") in 0 until buttons.indexOf("TvPillButton("))
        assertTrue(buttons.contains("modifier = Modifier.focusRequester(memory.fallback),"))
        assertTrue("no play: the first focus on «Suscribirme»", buttons.contains("if (canPlay) Modifier else Modifier.focusRequester(memory.fallback)"))
        // Row 2384: the bio and the shelves' buttons share what is left under the play's row, and scroll there.
        assertTrue(artist.contains("                        .weight(1f)\n                        .fillMaxWidth()\n                        .tvEdgeFade(leftScroll)\n                        .verticalScroll(leftScroll)"))
        assertTrue("the play's row comes first", artist.indexOf("TvPlayButton(") in 0 until artist.indexOf(".verticalScroll(leftScroll)"))
        // At 960 dp the columns (0.38 / 0.34 of the width, less 72 dp of margins) hold the 76 dp play and a 52 dp button beside it.
        assertTrue(0.38 * 960 - 72 >= 76 + 14 + 52)
        assertTrue(0.34 * 960 - 72 >= 76 + 12 + 52)
    }

    @Test
    fun `pressing the open tab again scrolls the TV screen up and lands on its first row`() {
        val memory = main("ui/tv/TvFocusMemory.kt")
        assertTrue(memory.contains("AuraScrollToTopOnReselect(navController) {"))
        assertTrue(memory.contains("if (topHasFocus) return@AuraScrollToTopOnReselect"))
        for (screen in listOf("TvHomeScreen.kt", "TvSearchScreens.kt", "TvNovedadesScreen.kt", "TvLibraryScreen.kt")) {
            val src = main("ui/tv/$screen")
            assertTrue(screen, src.contains("memory.ScrollToTopOnReselect(navController) {"))
            val first = if (screen == "TvHomeScreen.kt") main("ui/tv/TvHomeTop.kt") else src
            assertTrue(screen, first.contains(".tvTop(memory"))
        }
        // MainActivity still sets the flag the phone screens read.
        assertTrue(
            main("MainActivity.kt").substringAfter("val onTvTabClick").substringBefore("val onTvSettingsClick")
                .contains("savedStateHandle?.set(\"scrollToTop\", true)"),
        )
    }

    @Test
    fun `Buscar never opens on the text field, and the keyboard waits for OK`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        val field = search.substringAfter("TvSearchField(\n").substringBefore("TvAccentPill(")
        assertFalse("the field is not the first focus", field.contains("memory.fallback"))
        assertTrue(search.contains("memory.RestoreFocus(ready = historyOrNull != null)"))
        assertTrue(search.contains("modifier = Modifier.fillMaxSize().focusRequester(memory.fallback).focusRestorer(),"))
        assertTrue("typed text: the microphone", search.contains("if (query.text.isNotEmpty()) Modifier.focusRequester(memory.fallback) else Modifier"))
        assertTrue(search.contains("readOnly = !editing,"))
        assertTrue(search.contains("if (event.type == KeyEventType.KeyUp) editing = true"))
        assertTrue(search.contains("LaunchedEffect(focused) { if (!focused) editing = false }"))
    }

    @Test
    fun `the TV search shelves never crash on a repeated id`() {
        val search = main("ui/tv/TvSearchScreens.kt")
        assertTrue(search.contains("itemsIndexed(section.items, key = { position, item -> \"\${section.title}/\${item.id}/\$position\" })"))
        assertFalse(search.contains("items(section.items, key = { it.id })"))
        // The same key as the Aura results (docs/CRASH_REPORTS.md, crash 4).
        assertTrue(main("ui/newui/AuraSearchResultScreen.kt").contains("key = { index, item -> \"\${summary.title}/\${item.id}/\$index\" },"))
    }

    @Test
    fun `the TV search results put the artists first and keep the rest in YouTube's order`() {
        // Row 934: «Todo» on the TV drew YouTube's raw order, with the Artists shelf near the end.
        val song = SearchSummary("Canciones", listOf(SongItem(id = "s", title = "S", artists = listOf(Artist("A", "a")), thumbnail = "t")))
        val video = SearchSummary("Vídeos", listOf(SongItem(id = "v", title = "V", artists = emptyList(), thumbnail = "t")))
        val album = SearchSummary("Álbumes", listOf(AlbumItem(browseId = "b", playlistId = "p", title = "B", artists = null, thumbnail = "t")))
        val artists = SearchSummary(
            "Artistas",
            listOf(ArtistItem(id = "a", title = "A", thumbnail = "t", shuffleEndpoint = null, radioEndpoint = null)),
        )
        val empty = SearchSummary("Vacío", emptyList())
        assertEquals(
            listOf("Artistas", "Canciones", "Vídeos", "Álbumes", "Vacío"),
            tvArtistsFirst(listOf(song, video, album, artists, empty)).map { it.title },
        )
        assertEquals(emptyList<SearchSummary>(), tvArtistsFirst(emptyList()))
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("tvArtistsFirst(summary?.summaries.orEmpty()).forEachIndexed { index, section ->"))
    }

    @Test
    fun `the Inicio mood page and the see-all grid never crash on a repeated id`() {
        // Row 932: these lists key raw YouTube ids, so a repeat is dropped before it reaches the key. The artist page draws the
        // shelves of ArtistDiscography.shelves, which never repeat an id within a shelf (ArtistDiscographyTest); an id can
        // still be in two shelves, each its own LazyRow. Its «Ver todo» gets the shelf's own items without repeated releases.
        assertTrue(main("ui/tv/TvHomeScreen.kt").contains("items(list.distinctBy { it.id }, key = { it.id }) { yt ->"))
        assertTrue(main("ui/tv/TvSearchScreens.kt").contains("items(itemsPage?.items.orEmpty().distinctBy { it.id }, key = { it.id }) { yt ->"))
        val artist = main("ui/tv/TvArtistScreen.kt")
        assertTrue(artist.contains("private class TvArtistShelf(val index: Int, val section: ArtistSection, val items: List<YTItem>, val all: List<YTItem>)"))
        assertTrue(artist.contains("val drawn = ArtistDiscography.shelves(onlineSections.map { it.items })"))
        assertTrue(artist.contains("drawn[index].takeIf { it.isNotEmpty() }?.let { TvArtistShelf(index, section, it, ArtistDiscography.dedupe(section.items)) }"))
        assertTrue(artist.contains("val sectionItems = shelf.items"))
        assertTrue(artist.contains("items(sectionItems, key = { it.id }) { yt ->"))
        assertTrue(artist.contains("sectionItems = shelf.all,"))
    }

    @Test
    fun `a television starts with the small cover cache, phones as before, and the sent log names the tier`() {
        // Row 932: TV only; phones keep the 40% cache. A LOW-tier TV already had 15%, so the header says which case it is.
        assertTrue(main("App.kt").contains("val memCachePercent = if (perfMode || iad1tya.echo.music.utils.DeviceForm.isTelevision(this)) 0.15 else 0.40"))
        assertTrue(main("utils/DiagnosticHeader.kt").contains("lowRam=\${am.isLowRamDevice} tier=\${DeviceCapabilities.tier(context)}"))
    }

    @Test
    fun `a television keeps the screen on while anything plays, on every screen of the shell`() {
        // Row 933: the view's flag (the lyrics and the expanded-player switch clear the window's), on a real TV or a box without
        // a touchscreen set to «TV» (a tablet or phone set to «TV» keeps the video-only rule), in the host the shell always
        // composes, not only while the player is open.
        val host = main("ui/tv/TvNowPlaying.kt").substringAfter("internal fun TvPlayerHost(").substringBefore("if (open) {")
        assertTrue(host.contains("!context.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_TOUCHSCREEN)"))
        assertTrue(host.contains("val realTv = LocalDeviceForm.current?.detected == DeviceFormFactor.TV || noTouchscreen"))
        // Read before the `||`, never behind a short circuit.
        assertTrue(host.indexOf("val noTouchscreen = remember(context) {") in 0 until host.indexOf("val realTv = "))
        assertTrue(host.contains("DisposableEffect(videoMode, isPlaying, realTv) {"))
        assertTrue(host.contains("view.keepScreenOn = videoMode && isPlaying || realTv && isPlaying"))
        assertTrue(host.contains("onDispose { view.keepScreenOn = false }"))
        val chrome = main("ui/tv/TvShell.kt").substringAfter("private fun TvShellChromeContent(").substringBefore("if (showTopBar) {")
        assertTrue("composed whatever the screen", chrome.contains("TvPlayerHost("))
    }

    @Test
    fun `the TV lyrics are white, bigger and on a dark veil, the phone keeps its look`() {
        // Row 935: «cuando activo la letra casi no se distingue» (cover-tinted ink at 0.35 over the artist's photo).
        val player = main("ui/tv/TvNowPlaying.kt")
        val veil = "if (showLyrics) Box(Modifier.fillMaxSize().background(TvColors.Ground.copy(alpha = TV_LYRICS_VEIL_ALPHA)))"
        assertTrue(player.contains(veil))
        assertTrue("over the photo, under the lyrics", player.indexOf("if (!showVideo) TvPlayerBackdrop(url = backdropUrl)") < player.indexOf(veil))
        // «Letra» opens over a playing video too: the veil is composed after the video surface and its cover, never under them.
        assertTrue("over the video", player.indexOf("if (!videoFrameShown) TvPlayerBackdrop(url = backdropUrl)") < player.indexOf(veil))
        assertTrue("under the lyrics", player.indexOf(veil) < player.indexOf("if (showLyrics && meta != null) {"))
        val host = player.substringAfter("if (showLyrics && meta != null) {").substringBefore("InlineLyricsView(")
        assertTrue(host.contains("LocalLyricsInk provides TvColors.OnGround,"))
        assertTrue(host.contains("LocalLyricsInactiveAlpha provides TV_LYRICS_INACTIVE_ALPHA,"))
        assertTrue(host.contains("LocalLyricsTextScale provides TV_LYRICS_TEXT_SCALE,"))
        assertTrue("brighter than the phone's 0.5, still under the sung line", TV_LYRICS_INACTIVE_ALPHA > 0.5f && TV_LYRICS_INACTIVE_ALPHA < 1f)
        assertTrue(TV_LYRICS_TEXT_SCALE > 1f)
        assertTrue(TV_LYRICS_VEIL_ALPHA > 0.5f && TV_LYRICS_VEIL_ALPHA < 1f)
        // Everywhere else the classic look: the defaults, provided by the TV player only; the Aura phone calls keep the cover ink (row 373).
        val lyrics = main("ui/component/Lyrics.kt")
        assertTrue(lyrics.contains("val LocalLyricsInactiveAlpha = compositionLocalOf { 0.5f }"))
        assertTrue(lyrics.contains("val LocalLyricsTextScale = compositionLocalOf { 1f }"))
        assertTrue(lyrics.contains("else -> inactiveLineAlpha"))
        assertTrue(lyrics.contains("val lyricsTextSize = rememberPreference(LyricsTextSizeKey, 24f).value * LocalLyricsTextScale.current"))
        val providers = File(root, "app/src/main/kotlin").walkTopDown().filter { it.extension == "kt" }
            .filter { it.readText().let { src -> src.contains("LocalLyricsInactiveAlpha provides") || src.contains("LocalLyricsTextScale provides") } }
            .map { it.name }.toList()
        assertEquals(listOf("TvNowPlaying.kt"), providers)
        for (aura in listOf("ui/newui/AuraPlayer.kt", "ui/newui/AuraLyricsScreen.kt", "ui/newui/AuraQueue.kt")) {
            // Row 1047: the same ink, plus the new design player's face.
            assertTrue(aura, main(aura).contains("AuraLyricsInk(playerFace = "))
        }
    }

    @Test
    fun `focus retries look at the answer, and the queue closes whatever its animation did`() {
        val memory = main("ui/tv/TvFocusMemory.kt")
        assertTrue(memory.contains("runCatching { requester.requestFocus(FocusDirection.Enter) }.getOrDefault(false)"))
        for (f in tvFiles) {
            val src = f.readText()
            assertFalse("${f.name}: a request that never fails is no retry", Regex("""requestFocus\(\)\s*\}\.isSuccess""").containsMatchIn(src))
        }
        val restore = memory.substringAfter("internal fun TvFocusMemory.RestoreFocus(").substringBefore("\n}\n")
        assertTrue(restore.contains("if (tvRequestFocus(requester)) return@LaunchedEffect"))
        assertTrue("the remembered card gone: the default focus", restore.contains("if (tvRequestFocus(fallback)) return@LaunchedEffect"))
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("if (tvRequestFocus(playerFocus)) return@LaunchedEffect"))
        assertTrue(main("ui/tv/TvShell.kt").contains("if (tvRequestFocus(first)) return@LaunchedEffect"))
        // Back while the queue opens: it closes once the sheet is down again; the opening never has to finish.
        assertTrue(player.contains("snapshotFlow { queueState.isCollapsed }.first { !it }"))
        assertFalse(player.contains("snapshotFlow { queueState.isExpanded }.first { it }"))
    }

    @Test
    fun `the remote can always see where it is and get back`() {
        val components = main("ui/tv/TvComponents.kt")
        assertTrue("cards: outline + pop", components.contains("TvColors.FocusOutline") && components.contains(".tvFocusScale(focused)"))
        assertTrue("shelves keep their place", components.contains(".focusRestorer()"))
        val memory = main("ui/tv/TvFocusMemory.kt")
        assertTrue("Back lands on the card left", memory.contains("rememberSaveable("))
        assertTrue(memory.contains("const val TV_FOCUS_RESTORE_ATTEMPTS = 20"))
        for (screen in listOf(
            "TvHomeScreen.kt", "TvSearchScreens.kt", "TvLibraryScreen.kt", "TvArtistScreen.kt", "TvCollectionScreens.kt", "TvNovedadesScreen.kt",
            "TvArtistItemsScreen.kt", "TvWrappedScreen.kt",
        )) {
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

    @Test
    fun `turning video on keeps the photo and a spinner until the picture really starts`() {
        // Row 937: «cuando elijo el modo vídeo le cuesta cargar» — nothing said it was loading, then black until the first frame.
        val player = main("ui/tv/TvNowPlaying.kt")
        assertTrue(player.contains("var videoFrameShown by remember(videoUrl) { mutableStateOf(false) }"))
        assertTrue(player.contains("DisposableEffect(playerConnection.player, videoUrl) {"))
        assertTrue("a warm decoder already drew (row 148: never an endless cover)", player.contains("videoFrameShown = p.videoSize.width > 0"))
        assertTrue(player.contains("override fun onRenderedFirstFrame() {\n                videoFrameShown = true"))
        assertTrue("media3's unknown size = the video renderer stopped", player.contains("videoFrameShown = videoSize.width > 0"))
        assertTrue(player.contains("onDispose { p.removeListener(listener) }"))
        val video = player.substringAfter("if (showVideo) {\n            PlayerVideoSurface(").substringBefore("Column(")
        assertTrue("over the picture until its first frame", video.contains("if (!videoFrameShown) TvPlayerBackdrop(url = backdropUrl)"))
        // The spinner never turns on its own for a whole song: resolving, or buffering before the first frame; never under Cast.
        assertTrue(
            player.contains(
                "val videoLoading = videoMode && !isCasting &&\n        (!showVideo || !videoFrameShown && playbackState == Player.STATE_BUFFERING)",
            ),
        )
        assertTrue(player.contains("if (videoLoading && !showLyrics) {"))
        // The surface is the shared one, bound by its own rules (row 43).
        assertTrue(player.contains("PlayerVideoSurface(\n                playerConnection = playerConnection,"))
    }

    @Test
    fun `the automatic lists draw the TV page on the TV form and keep every action of the Aura page`() {
        // Row 941: Me gusta, Descargado, Exportado, Mi Top and En caché opened from Inicio drew the phone page under the TV bar.
        // Merged with the 2.0.70-beta1 branch: ONE TV page for them, drawn by their routes; «Gestionar» opens the Aura page.
        val nav = main("ui/screens/NavigationBuilder.kt")
        for ((tvScreen, host) in listOf(
            "TvAutoPlaylistScreen" to "AutoPlaylistScreenHost", "TvCachePlaylistScreen" to "CachePlaylistScreenHost",
            "TvTopPlaylistScreen" to "TopPlaylistScreenHost",
        )) {
            assertTrue(tvScreen, nav.contains("if (rememberIsTvShell()) TvScaled { $tvScreen(navController) } else $host(navController, scrollBehavior)"))
        }
        for (route in listOf(
            "\$TV_AUTO_PLAYLIST_MANAGE_ROUTE/{playlist}", "\$TV_CACHE_PLAYLIST_MANAGE_ROUTE/{playlist}", "\$TV_TOP_PLAYLIST_MANAGE_ROUTE/{top}",
        )) {
            assertTrue(route, nav.contains("route = \"$route\","))
        }
        // No second TV page inside the Aura scaffold: on the TV it is what «Gestionar» shows.
        val collections = main("ui/newui/AuraCollectionScreens.kt")
        assertFalse(collections.contains("rememberIsTvShell()") || collections.contains("TvSongCollection("))
        val tv = main("ui/tv/TvCollectionScreens.kt")
        assertFalse(tv.contains("TvSongCollection("))
        val page = tv.substringAfter("private fun TvSongListPage(").substringBefore("internal fun TvAutoPlaylistScreen(")
        for (call in listOf(
            "auraStartSongCollectionShuffle(playerConnection, title, list, contextId, shufflePlayedSet, resetMemory)",
            "ActionLog.tap(ActionId.TV_COL_MANAGE); navController.navigateOnce(manageRoute)",
            "onSongMenu(song)",
            "if (videos) playerConnection.enterVideoModeIfNeeded(forceFromUserTap = true)",
        )) {
            assertTrue(call, page.contains(call))
        }
        // Each list keeps the Aura page's context id, order, song-menu flags and the sync of «Me gusta» on opening.
        assertTrue(tv.contains("contextId = \"AP:\$playlistId\","))
        assertTrue(tv.contains("auraSortedCachedSongs(cachedSongs, sortType, sortDescending)"))
        assertTrue(tv.contains("contextId = \"AP:top:\" + period.name,"))
        assertTrue(tv.contains("isFromCache = true,") && tv.contains("exportedVideoActionsOnly = videos,"))
        assertTrue(tv.contains("if (ytmSync && playlistId == \"liked\") viewModel.syncLikedSongs()"))
        // The phone header shuffles through the very same function.
        val header = collections.substringAfter("internal fun AuraCollectionHeader(").substringBefore("internal fun AuraCollectionCover(")
        assertTrue(header.contains("auraStartSongCollectionShuffle(playerConnection, queueTitle, songs, contextId, playedForStart, resetMemory)"))
        assertEquals("one shuffle body", 1, Regex("""ShuffleContexts\.seedPlayedIds\(""").findAll(collections).count())
    }

    @Test
    fun `an artist's see-all opens the TV pages and keeps every call of the Aura pages`() {
        // Row 942: «Canciones populares» (and every «Ver todo» of the artist) drew the phone page under the TV bar.
        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        val items = main("ui/newui/AuraArtistItemsScreen.kt")
        val grid = main("ui/newui/AuraAlbumGridScreens.kt")
        // Every section on the TV page, a list brought from another platform too (956: the TV page has that list's Aura buttons);
        // the phone keeps 2.0.70-beta1's playlist page for it.
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertFalse(nav.contains("externalList"))
        assertTrue(nav.contains("if (rememberIsTvShell()) {\n            TvScaled { TvArtistItemsScreen(navController) }"))
        assertTrue(items.contains("if (viewModel.isSongPlaylist) {\n        AuraExternalListScreen(navController, viewModel)"))
        // The same data and rules as the Aura page: the view model, the list's front-of-queue searches, the song-list test.
        assertTrue(tv.contains("viewModel: ArtistItemsViewModel = hiltViewModel(),"))
        assertTrue(tv.contains("viewModel.setListShown(listVisible)") && items.contains("viewModel.setListShown(listVisible)"))
        assertTrue(tv.contains("val asSongList = viewModel.isSongPlaylist || (pageItems.firstOrNull() is SongItem &&"))
        assertTrue(items.contains("val asSongList = viewModel.isSongPlaylist || (pageItems.firstOrNull() is SongItem &&"))
        // A song plays the page from it through ONE shared body; the TV never builds its own queue.
        assertTrue(items.contains("auraArtistItemsPlayFrom(playerConnection, title, pageItems, song, viewModel.sourceRoute)"))
        assertTrue(tv.contains("auraArtistItemsPlayFrom(playerConnection, title, pageItems, song, viewModel.sourceRoute)"))
        assertEquals("one queue body", 1, Regex("""ListQueue\(""").findAll(items).count())
        assertFalse(tv.contains("ListQueue(") || tv.contains("YouTubeQueue("))
        // A list of songs is the TV album page; a missing track keeps its place, dimmed and inert; «Reintentar» at the end.
        assertTrue(tv.contains("TvCollectionLayout(") && tv.contains("TvTrackRow("))
        assertTrue(tv.contains("enabled = !missing,"))
        val row = main("ui/tv/TvCollectionScreens.kt").substringAfter("internal fun TvTrackRow(").substringBefore("AuraCover(")
        assertTrue(row.contains("enabled = enabled,") && row.contains("Modifier.alpha(0.6f)"))
        assertTrue(tv.contains("viewModel.retryList()") && tv.contains("R.plurals.n_songs_unavailable"))
        // Lists and Apple releases open their list without playing; list tiles have no YouTube menu (the Aura grids' rule).
        assertEquals(2, Regex(Regex.escape("auraArtistOpenThisIs(navController, ArtistSectionBuffer.liveAlbumsArtistId ?: \"aura\", item)")).findAll(tv).count())
        assertEquals(2, Regex(Regex.escape("if (!ArtistLists.isListTile(item)) actions.menuYt(item)")).findAll(tv).count())
        // The buffered grid: its own copy per back-stack entry, its next pages and its songs through the Aura grid's functions.
        assertTrue(tv.contains("val section = viewModel { AuraArtistSectionGridState() }"))
        for (src in listOf(tv, grid)) {
            assertTrue(src.contains("AuraArtistSectionGridLoadMore(gridState, section)"))
            assertTrue(src.contains("auraArtistSectionPlaySong("))
        }
        assertEquals("one load-more body", 1, Regex("""loadArtistVideoSearchContinuation\(""").findAll(grid).count())
        assertFalse(tv.contains("loadArtistVideoSearchContinuation("))
    }

    @Test
    fun `every list of the TV opens a TV page and keeps every action of its Aura page`() {
        // Row 956 (owner 2026-12-05: «las listas en las que entro, de cualquier tipo, deben salir todas con la interfaz de Spotify»).
        val tv = main("ui/tv/TvArtistItemsScreen.kt")
        val external = main("ui/newui/AuraExternalListScreen.kt")
        // (1) A list of another platform: the Aura page's Aleatorio, Descargar, Buscar and Más, through the Aura page's own functions.
        val actions = tv.substringAfter("if (external) {").substringBefore("content = {")
        for (call in listOf(
            "auraExternalListShuffle(playerConnection, title, pageSongs, viewModel.sourceRoute)",
            "ActionLog.tap(ActionId.TV_COL_DOWNLOAD); downloadSongs = pageSongs",
            "ActionLog.tap(ActionId.TV_COL_SEARCH)",
            "YouTubeSelectionSongMenu(songSelection = pageSongs, onDismiss = menuState::dismiss, clearAction = {})",
            "TvSearchField(",
        )) {
            assertTrue(call, actions.contains(call))
        }
        assertTrue(tv.contains("AuraDownloadSheet(songs = downloadItems, title = listTitle, offlineState = downloadState"))
        assertTrue(tv.contains("rememberAuraSongItemsDownloadState(") && external.contains("val downloadState = rememberAuraSongItemsDownloadState(songs)"))
        assertTrue(tv.contains("auraExternalListRows(pageItems.filterIsInstance<SongItem>(), query.text)"))
        assertTrue(external.contains("val shownRows = remember(rows, query) { auraExternalListRows(rows, query) }"))
        assertTrue(external.contains("onShuffle = { auraExternalListShuffle(playerConnection, title, songs, viewModel.sourceRoute) },"))
        assertEquals("one shuffle body", 1, Regex("""startShuffled = true""").findAll(external).count())
        // Back closes the search first (the Aura page's rule), the remote back on «Buscar».
        assertTrue(tv.contains("if (searching) {\n        BackHandler {\n            tvRequestFocus(searchButton)"))
        // The buttons wait while the list is matched (beta1's rule); the play keeps the first focus but does nothing until then.
        assertTrue(tv.contains("val listFilling by viewModel.listFilling.collectAsState()"))
        assertTrue(tv.contains("val ready = pageSongs.isNotEmpty() && !listFilling"))
        assertEquals("play, queue, shuffle, download, more", 5, Regex("""enabled = ready,""").findAll(tv).count())
        val play = main("ui/tv/TvComponents.kt").substringAfter("internal fun TvPlayButton(").substringBefore("internal fun TvBackdrop(")
        assertTrue(play.contains("onClick = { if (enabled) onClick() },"))
        assertFalse("still focusable while it waits", play.contains("enabled = enabled,"))
        // Its own cover and where it comes from, as on its Aura page; the dimmed rows and «Reintentar» stay (row 942).
        assertTrue(tv.contains("viewModel.listCover?.takeIf { it.isNotBlank() }?.let { listOf(it) }"))
        assertTrue(tv.contains("R.string.artist_bio_source_spotify") && tv.contains("R.string.album_description_source_apple"))
        // (2) The TV grids wear the colour of what is playing, as beta1's «Tu biblioteca».
        val gridPage = tv.substringAfter("internal fun TvGridPage(")
        assertTrue(gridPage.contains("val wash = rememberTvPlayingTint()") && gridPage.contains(".tvGround()\n            .tvCoverWash(wash),"))
        assertTrue(tv.substringAfter("private fun TvArtistGrid(").substringBefore("internal fun TvGridPage(").contains("TvGridPage("))
        // (3) An artist's «Tu biblioteca»: the classic page's view model, queue and shuffle; «Gestionar» opens that page (its order).
        val lists = main("ui/tv/TvLibraryListScreens.kt")
        val classic = main("ui/screens/artist/ArtistSongsScreen.kt")
        assertTrue(lists.contains("viewModel: ArtistSongsViewModel = hiltViewModel(),"))
        assertTrue(lists.contains("artistSongsShuffle(playerConnection, name, songs, contextId, playedForStart, resetMemory)"))
        assertTrue(classic.contains("artistSongsShuffle(playerConnection, artist?.artist?.name, songs, artistShuffleContextId, artistPlayedForStart, resetMemory)"))
        assertTrue(lists.contains("val contextId = artist?.id?.let { \"AR:\$it\" }") && classic.contains("val artistShuffleContextId = artist?.id?.let { \"AR:\$it\" }"))
        assertTrue(lists.contains("navController.navigateOnce(\"\$TV_ARTIST_SONGS_MANAGE_ROUTE/\$artistId?ownLibrary=\$ownLibrary&matchName=\${android.net.Uri.encode(matchName)}\")"))
        val nav = main("ui/screens/NavigationBuilder.kt")
        assertTrue(
            nav.contains(
                "route = \"\$TV_ARTIST_SONGS_MANAGE_ROUTE/{artistId}?ownLibrary={ownLibrary}&matchName={matchName}\",",
            ),
        )
        assertTrue(nav.substringAfter("route = \"\$TV_ARTIST_SONGS_MANAGE_ROUTE/").substringBefore("composable(").contains("ArtistSongsScreen(navController, scrollBehavior)"))
        // (4) «Álbumes favoritos»: the Aura grid's view model; OK opens the album, the long press its menu (the Aura grid's AlbumMenu).
        assertTrue(lists.contains("viewModel: FavoriteAlbumsViewModel = hiltViewModel(),"))
        assertTrue(lists.contains("actions.openLocal(album)") && lists.contains("actions.menuLocal(album)"))
        assertTrue(lists.contains("TvGridPage("))
        assertTrue(main("ui/tv/TvTiles.kt").contains("is Album -> AlbumMenu(originalAlbum = item, navController = navController, onDismiss = menuState::dismiss)"))
    }
}
