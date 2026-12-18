package iad1tya.echo.music.reco

import com.music.innertube.models.PlaylistItem
import iad1tya.echo.music.ui.newui.auraHomePins
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1001 (owner 2026-12-06): «El Descubrimiento semanal y Recomendados por IA lo quiero pineado en el Inicio, solo allí; no
 * quiero que se repita en otro lado» — asked to choose: «Fijadas en Inicio, nada en Biblioteca». Supersedes row 955 for these two
 * lists.
 */
class AuraListHomePinGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path moved", it.isFile) }.readText()

    private fun pin(id: String) = PlaylistItem(
        id = id, title = id, author = null, songCountText = null, thumbnail = null,
        playEndpoint = null, shuffleEndpoint = null, radioEndpoint = null,
    )

    private val mine = pin("PLmine")
    private val ai = pin("AURA_AI_RECS")
    private val weekly = pin("AURA_WEEKLY")
    private val other = pin("LPother")

    @Test
    fun `the two lists go first in Inicio, weekly then AI, each only while its switch is on and it has songs`() {
        val pinned = listOf(mine, ai, weekly, other)
        assertEquals(listOf(weekly, ai, mine, other), auraHomePins(pinned, showPinned = true, weeklyReady = true, aiReady = true))
        assertEquals(listOf(ai, mine, other), auraHomePins(pinned, showPinned = true, weeklyReady = false, aiReady = true))
        assertEquals(listOf(weekly, mine, other), auraHomePins(pinned, showPinned = true, weeklyReady = true, aiReady = false))
        // «Mostrar accesos fijados» off hides the user's own pins only: the two lists took the place of their sections.
        assertEquals(listOf(weekly, ai), auraHomePins(pinned, showPinned = false, weeklyReady = true, aiReady = true))
        // Unpinned by the user: it is not brought back, ready or not.
        assertEquals(listOf(mine), auraHomePins(listOf(mine), showPinned = true, weeklyReady = true, aiReady = true))
    }

    @Test
    fun `each list is pinned in Inicio once, an unpin is respected, and the pin stays on this device`() {
        val p = main("reco/AuraListHomePin.kt")
        val once = p.indexOf("if (id in context.dataStore.data.first()[HomeAutoPinnedKey].orEmpty()) return")
        val insert = p.indexOf("database.speedDialDao.insert(SpeedDialItem(id = id, title = title, thumbnailUrl = cover, type = \"LOCAL_PLAYLIST\"))")
        val mark = p.indexOf("context.dataStore.edit { it[HomeAutoPinnedKey] = it[HomeAutoPinnedKey].orEmpty() + id }")
        assertTrue(once in 0 until insert && insert < mark)
        assertTrue("a pin the user already has is only marked", p.contains("if (!database.speedDialDao.isPinned(id).first()) {"))
        assertTrue(main("constants/LibraryPinKeys.kt").contains("val HomeAutoPinnedKey = stringSetPreferencesKey(\"homeAutoPinnedV1\")"))
        // LOCAL_PLAYLIST has no sync code: the device sync does not carry the pin (each device pins the list it builds).
        val sync = main("devicesync/LibraryPinsBackend.kt").substringAfter("private fun homeCode(").substringBefore("private fun homeType(")
        assertTrue(sync.contains("\"PLAYLIST\" -> \"P\"") && !sync.contains("LOCAL_PLAYLIST"))
    }

    @Test
    fun `the workers pin after the list exists, on a cold start and when the weekly switch comes back on`() {
        val w = main("reco/WeeklyDiscoveryWorker.kt")
        val refresh = w.substringAfter("private suspend fun refresh(").substringBefore("private suspend fun youTubeRelated(")
        assertTrue(refresh.indexOf("AuraListHomePin.pinOnce(applicationContext, database, PLAYLIST_ID, name)") > refresh.indexOf("database.withTransaction {"))
        val kick = w.substringAfter("suspend fun enqueueIfStale(context: Context) {")
        // Owner 2026-12-18: always on, no switch read before the cold-start pin.
        assertFalse(w.contains("WeeklyDiscoveryKey"))
        assertTrue(kick.indexOf("if (existing != null) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, existing.name)") > kick.indexOf("val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist"))
        assertTrue(kick.indexOf("val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist") >= 0)
        val show = w.substringAfter("suspend fun showInLibrary(").substringBefore("suspend fun enqueueIfStale(")
        assertTrue(show.contains("if (shown) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, existing.name)"))

        val a = main("reco/AutoRecoPlaylistWorker.kt")
        // Owner 2026-12-18: always on, no switch (it was default ON since 2026-12-08, read as `== false`).
        assertFalse(a.contains("AiRecommendedPlaylistKey"))
        val aiRefresh = a.substringAfter("private suspend fun refresh(").substringBefore("private suspend fun buildTasteFallback(")
        assertTrue(aiRefresh.indexOf("AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, PLAYLIST_NAME)") > aiRefresh.indexOf("database.withTransaction {"))
        val aiKick = a.substringAfter("suspend fun enqueueIfStale(context: Context) {")
        assertTrue(aiKick.indexOf("if (existing != null) AuraListHomePin.pinOnce(context, database, PLAYLIST_ID, PLAYLIST_NAME)") > aiKick.indexOf("val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist"))
        assertTrue(aiKick.indexOf("val existing = database.getPlaylistById(PLAYLIST_ID)?.playlist") >= 0)
    }

    @Test
    fun `Inicio has no section of its own for them, on the phone and on the TV`() {
        val sections = main("ui/screens/HomeScreen.kt").substringAfter("sealed class HomeSection(").substringBefore("internal fun computeHomeSections(")
        assertFalse(sections.contains("data object AiRecommended") || sections.contains("data object WeeklyDiscovery"))
        // Remembered: a play/pause recomposition does not rebuild the quick access.
        val pins = "val pins = remember(speedDialItems, showSpeedDial, weeklyReady, aiReady) { auraHomePins(speedDialItems, showSpeedDial, weeklyReady, aiReady) }"
        for (file in listOf("ui/newui/AuraHomeScreen.kt", "ui/tv/TvHomeScreen.kt")) {
            val home = main(file)
            assertTrue(file, home.contains(pins))
            assertFalse(file, home.contains("aura_ai_recommended") || home.contains("aura_home_weekly") || home.contains("\"tv_ai\"") || home.contains("\"tv_weekly\""))
        }
        // The hero's last-but-one fallback still plays the AI list's songs (it never depended on the section).
        assertTrue(main("ui/newui/AuraHomeScreen.kt").contains("?: shown.claim(aiHeroSongs) { it.id }?.also { heroKind = AuraHeroKind.AI }"))
    }

    @Test
    fun `nothing of them in Biblioteca - not in Listas, phone and TV, and no Library pin from their menu`() {
        val lists = main("viewmodels/LibraryViewModels.kt").substringAfter("class LibraryPlaylistsViewModel").substringBefore("class ArtistSongsViewModel")
        assertTrue(lists.contains("list.filterNot { it.id in iad1tya.echo.music.reco.AuraListHomePin.IDS }.filterYoutubeShorts(hideYoutubeShorts)"))
        assertTrue(main("ui/tv/TvLibraryScreen.kt").contains("playlistsViewModel: LibraryPlaylistsViewModel = hiltViewModel()"))
        assertTrue(main("ui/menu/PlaylistMenu.kt").contains("playlist.id !in iad1tya.echo.music.reco.AuraListHomePin.IDS"))
        assertEquals(setOf("AURA_WEEKLY", "AURA_AI_RECS"), AuraListHomePin.IDS)
    }

    @Test
    fun `not in the widget nor in Android Auto either - solo alli`() {
        // Row 1510: the playlist widget was removed at the owner's request, so no widget lists them at all.
        assertFalse(File(root, "app/src/main/kotlin/com/music/echo/widget/PlaylistWidgetManager.kt").exists())
        val auto = main("playback/MediaLibrarySessionCallback.kt")
        assertTrue(auto.contains("database.playlistsByCreateDateAsc().first()\n                                .filterNot { it.id in iad1tya.echo.music.reco.AuraListHomePin.IDS }"))
    }

    @Test
    fun `turning a switch back on pins its list in Inicio again, an unpin holds while it stays on`() {
        val p = main("reco/AuraListHomePin.kt")
        assertTrue(p.contains("context.dataStore.edit { it[HomeAutoPinnedKey] = it[HomeAutoPinnedKey].orEmpty() - id }"))
        val switched = p.substringAfter("fun switchedOn(")
        assertTrue("the mark goes before the run that pins", switched.indexOf("forget(app, id)") in 0 until switched.indexOf("then()"))
        val show = main("reco/WeeklyDiscoveryWorker.kt").substringAfter("suspend fun showInLibrary(").substringBefore("suspend fun enqueueIfStale(")
        val forget = show.indexOf("if (shown) AuraListHomePin.forget(context, PLAYLIST_ID)")
        assertTrue("weekly: forgotten even when the list does not exist yet", forget >= 0 && forget < show.indexOf("?: return"))
        // Owner 2026-12-18: the AI list has no switch any more (always on), so nothing in Ajustes turns it on or forgets its pin.
        val ai = main("ui/screens/settings/AiSettings.kt")
        assertFalse(ai.contains("AuraListHomePin.switchedOn(") || ai.contains("AiRecommendedPlaylistKey"))
        assertTrue("«Refrescar ahora» stays", ai.contains("AutoRecoPlaylistWorker.runNow(context)"))
        // Nothing clears it on a cold start: only the switch does.
        for (file in listOf("reco/WeeklyDiscoveryWorker.kt", "reco/AutoRecoPlaylistWorker.kt")) {
            assertTrue(file, !main(file).substringAfter("suspend fun enqueueIfStale(context: Context) {").contains("forget("))
        }
        assertTrue("its dead Inicio header flow is gone", !main("viewmodels/HomeViewModel.kt").contains("val aiRecommendedPlaylist"))
    }
}
