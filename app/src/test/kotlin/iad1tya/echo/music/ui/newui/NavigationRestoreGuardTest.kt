package iad1tya.echo.music.ui.newui

import androidx.compose.runtime.mutableStateOf
import com.music.innertube.models.ArtistItem
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-02: «cuando yo exploré con ellos hacia adelante y hacia atrás, me devuelva donde estaba exactamente».
 *
 * A lazy list restores its position from the back-stack entry, but only if nothing sends it to the top on the way back and the
 * first frame after the return already has its rows (a first frame with only the header clamps the restored index to it). The
 * rule of the scroll reset is pure; the wiring is pinned as source text (there is no Compose runtime in the unit job).
 */
class NavigationRestoreGuardTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    private fun artist(id: String) = ArtistItem(id = id, title = id, thumbnail = null, shuffleEndpoint = null, radioEndpoint = null)

    @Test
    fun `only the first run after a return, with the key already shown, keeps the place`() {
        assertFalse("volver con la misma búsqueda", auraScrollResetNeeded(firstRunSinceComposed = true, handledKey = "q", key = "q"))
        assertTrue("primera vez en la pantalla", auraScrollResetNeeded(firstRunSinceComposed = true, handledKey = null, key = "q"))
        assertTrue("volver con otra clave", auraScrollResetNeeded(firstRunSinceComposed = true, handledKey = "q", key = "r"))
        assertTrue("resultados nuevos sin salir", auraScrollResetNeeded(firstRunSinceComposed = false, handledKey = "q", key = "q"))
    }

    @Test
    fun `the gate remembers the key and only skips once`() {
        val saved = mutableStateOf<String?>("rock")
        val gate = AuraScrollResetGate(saved)
        assertFalse(gate.shouldReset("rock"))
        assertTrue(gate.shouldReset("rock"))
        assertTrue(gate.shouldReset("pop"))
        assertEquals("pop", saved.value)
    }

    @Test
    fun `the open result is found again by its id in any list the screen holds`() {
        val lists = sequenceOf(listOf(artist("a")), listOf(artist("b"), artist("c")))
        assertEquals("c", auraYtResultById("c", lists)?.id)
        assertNull(auraYtResultById("z", lists))
    }

    @Test
    fun `search lists reset through the gate and bring the open detail back`() {
        val results = main("ui/newui/AuraSearchResultScreen.kt")
        assertTrue(results.contains("if (!filterResetGate.shouldReset(searchFilter?.value.orEmpty())) return@LaunchedEffect"))
        assertTrue(results.contains("if (!firstResultResetGate.shouldReset(firstResultId)) return@LaunchedEffect"))
        assertTrue(results.contains("var pickedYtId by rememberSaveable { mutableStateOf<String?>(null) }"))
        assertTrue(results.contains("SideEffect { pickedYtId = (picked as? AuraSearchPick.Yt)?.item?.id }"))
        val suggestions = main("ui/newui/AuraSearchSuggestions.kt")
        assertTrue(suggestions.contains("if (!resetGate.shouldReset(query)) return@LaunchedEffect"))
        assertTrue(suggestions.contains("SideEffect { pickedYtId = (picked as? AuraSearchPick.Yt)?.item?.id }"))
        assertTrue("también una canción local", suggestions.contains("SideEffect { pickedLocalId = (picked as? AuraSearchPick.Local)?.item?.id }"))
        val gate = main("ui/newui/AuraScrollRestore.kt")
        assertTrue("la clave vive en el estado guardado de la entrada", gate.contains("rememberSaveable { mutableStateOf<String?>(null) }"))
    }

    @Test
    fun `the local playlist has its rows on the first frame after a return`() {
        val src = main("ui/newui/AuraLocalPlaylistScreen.kt")
        assertTrue(src.contains("val mutableSongs = remember { mutableStateListOf<PlaylistSong>().apply { addAll(songs) } }"))
        assertTrue("songs se lee antes de sembrar", src.indexOf("val songs by viewModel.playlistSongs.collectAsState()") in 0 until src.indexOf("val mutableSongs ="))
    }

    @Test
    fun `the artist see-all grid keeps its own section per back-stack entry`() {
        val src = main("ui/newui/AuraAlbumGridScreens.kt")
        assertTrue(src.contains("val section = viewModel { AuraArtistSectionGridState() }"))
        assertFalse("nada se relee del búfer global al recomponer", src.contains("remember { mutableStateOf(ArtistSectionBuffer.items) }"))
        assertTrue("cargar más sigue escribiendo el búfer", src.contains("ArtistSectionBuffer.items = merged"))
    }

    @Test
    fun `lists whose rows come from a flow read a StateFlow, not an empty initial value`() {
        val home = main("ui/newui/AuraHomeScreen.kt")
        assertTrue(home.contains("val pinnedPodcasts by viewModel.pinnedPodcasts.collectAsState()"))
        assertTrue(main("viewmodels/HomeViewModel.kt").contains("podcastRepository.pinnedShows.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())"))
        val tabs = main("ui/newui/AuraLibraryTabs.kt")
        assertTrue(tabs.contains("val downloadedAlbumIds by viewModel.downloadedAlbumIds.collectAsState()"))
        assertTrue(tabs.contains("val downloadedPlaylistIds by viewModel.downloadedPlaylistIds.collectAsState()"))
        assertFalse(tabs.contains("WithDownloads().collectAsState(initial = emptyList())"))
    }
}
