package iad1tya.echo.music.ui.tv

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-06 (T7b6): «Modo TV: todas las pantallas que ofrece el modo TV deben estar con el estilo Spotify y esa modalidad
 * de exploración, sin importar nada (excepto Ajustes, que se queda normal)». Historial, Local, Podcasts, Estadísticas, Cuenta and
 * the recognition history draw a TV page on the TV form, on the design screen; every other form keeps its page on the same route;
 * whatever the TV page does not show stays one «Gestionar» / «Buscar» away, on the full page (row ROWL6A).
 */
class TvRemainingScreensGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the remaining TV routes draw the TV page on the TV form, the phone keeps its page`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        for ((tvScreen, phone) in listOf(
            "TvHistoryScreen" to "HistoryScreen", "TvLocalSongsScreen" to "LocalSongScreen", "TvPodcastScreen" to "PodcastScreen",
            "TvRecognitionHistoryScreen" to "RecognitionHistoryScreen",
        )) {
            assertTrue(tvScreen, nav.contains("if (rememberIsTvShell()) TvScaled { $tvScreen(navController) } else $phone(navController)"))
        }
        // Estadísticas and Cuenta keep the two-pane Ajustes frame everywhere but the TV form.
        assertTrue(
            nav.contains(
                "if (rememberIsTvShell()) {\n            TvScaled { TvStatsScreen(navController) }\n        } else {\n" +
                    "            AuraSettingsPaneFrame(navController, it) {\n                StatsScreenHost(navController)",
            ),
        )
        assertTrue(
            nav.contains(
                "if (rememberIsTvShell()) {\n            TvScaled { TvAccountScreen(navController) }\n        } else {\n" +
                    "            AuraSettingsPaneFrame(navController, it) {\n                AccountScreen(navController, scrollBehavior)",
            ),
        )
        assertTrue("the welcome flow opens Local by this route", nav.contains("composable(\"local_songs\")"))
    }

    @Test
    fun `whatever the TV page leaves out is one press away, on the full page`() {
        val nav = main("ui/screens/NavigationBuilder.kt")
        for ((route, page) in listOf(
            "TV_HISTORY_MANAGE_ROUTE" to "HistoryScreen(navController)",
            "TV_LOCAL_SONGS_MANAGE_ROUTE" to "LocalSongScreen(navController)",
            "TV_STATS_MANAGE_ROUTE" to "StatsScreenHost(navController)",
            "TV_PODCASTS_MANAGE_ROUTE" to "PodcastScreen(navController)",
            "TV_RECOGNITION_HISTORY_MANAGE_ROUTE" to "RecognitionHistoryScreen(navController)",
        )) {
            assertTrue(route, nav.contains("composable($route) {\n        $page\n    }"))
        }
        for ((file, route) in listOf(
            "ui/tv/TvHistoryScreen.kt" to "navController.navigate(TV_HISTORY_MANAGE_ROUTE)",
            "ui/tv/TvHistoryScreen.kt" to "navController.navigate(TV_RECOGNITION_HISTORY_MANAGE_ROUTE)",
            "ui/tv/TvLocalSongsScreen.kt" to "navController.navigate(TV_LOCAL_SONGS_MANAGE_ROUTE)",
            "ui/tv/TvStatsScreen.kt" to "navController.navigate(TV_STATS_MANAGE_ROUTE)",
            "ui/tv/TvPodcastScreen.kt" to "navController.navigate(TV_PODCASTS_MANAGE_ROUTE)",
        )) {
            assertTrue("$file: $route", main(file).contains(route))
        }
    }

    @Test
    fun `the TV pages play, open and offer menus through the phone pages' rules`() {
        // Local: the same list in the same order (one body) and the same queue context Android Auto reads.
        val local = main("ui/screens/library/LocalSongScreen.kt")
        val tvLocal = main("ui/tv/TvLocalSongsScreen.kt")
        assertTrue(local.contains("derivedStateOf { localVisibleSongs(songs, query, sortType, sortDescending, collator, albumPositions) }"))
        assertTrue(tvLocal.contains("localVisibleSongs(songs, \"\", sortType, sortDescending, collator, albumPositions)"))
        assertEquals("one sort body", 1, Regex("""LocalSongSortType\.PLAY_TIME -> filteredSongs\.sortedBy""").findAll(local).count())
        assertTrue(tvLocal.contains("val contextId = \"local:music\"") && tvLocal.contains("contextId = contextId,"))
        // Estadísticas: one tap body for both pages (row 909: a phone or cloud song plays itself).
        val stats = main("ui/newui/AuraStatsScreen.kt")
        val tvStats = main("ui/tv/TvStatsScreen.kt")
        for (src in listOf(stats, tvStats)) {
            assertTrue(src.contains("auraStatsPlaySong(playerConnection, song, original, mediaMetadata?.id, shuffleQueueTitle)"))
        }
        assertEquals("one tap body", 1, Regex("""BestSourcePolicy\.sourceOf\(""").findAll(stats).count())
        assertFalse(tvStats.contains("BestSourcePolicy") || tvStats.contains("YouTubeQueue("))
        // Historial: the phone's queues and menus (the remote list refreshes after a removal).
        val history = main("ui/tv/TvHistoryScreen.kt")
        assertTrue(history.contains("playerConnection.playQueue(YouTubeQueue.radio(song.toMediaMetadata()))"))
        assertTrue(history.contains("onHistoryRemoved = { viewModel.fetchRemoteHistory() },"))
        assertTrue(history.contains("event = event.event,"))
        assertTrue(history.contains("database.query { deleteRecognitionHistoryById(item.id) }"))
        // Podcasts: the resume point and «recently played» of the phone page; Atrás leaves a show opened here.
        val podcasts = main("ui/tv/TvPodcastScreen.kt")
        assertTrue(podcasts.contains("viewModel.recordPlay(ep, show.feedUrl, show.artworkUrl)"))
        assertTrue(podcasts.contains("BackHandler(enabled = show != null && openedHere) {"))
        // Cuenta: each kind opens and offers its own menu.
        val account = main("ui/tv/TvAccountScreen.kt")
        for (call in listOf("YouTubePlaylistMenu(", "YouTubeAlbumMenu(", "YouTubeArtistMenu(", "navController.navigate(\"online_playlist/\${item.id}\")")) {
            assertTrue(call, account.contains(call))
        }
        // The TV look: the TV ground and components, never the phone's scaffold.
        for (file in listOf(
            "ui/tv/TvHistoryScreen.kt", "ui/tv/TvLocalSongsScreen.kt", "ui/tv/TvStatsScreen.kt", "ui/tv/TvPodcastScreen.kt",
            "ui/tv/TvAccountScreen.kt",
        )) {
            val src = main(file)
            assertTrue(file, src.contains("TvCollectionLayout(") || src.contains(".tvGround()"))
            assertFalse(file, src.contains("Scaffold(") || src.contains("TopAppBar("))
        }
    }
}
