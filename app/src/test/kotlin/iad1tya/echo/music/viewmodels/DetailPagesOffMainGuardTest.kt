package iad1tya.echo.music.viewmodels

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1070 (owner, beta8: entering albums, playlists and artists «le cuesta cargar»). InnerTube never changes dispatcher, so a
 * YouTube read called from a view model's main-thread coroutine decodes its whole browse answer on the main thread while the page
 * fades in. The album and artist reads run on IO, and the own-list and YouTube-list song pipelines (sort, liked pin, videos first)
 * on Default.
 */
class DetailPagesOffMainGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `the album and artist pages read YouTube off the main thread`() {
        val album = main("viewmodels/AlbumViewModel.kt")
        // Row 1719 (owner 2026-12-20): the same IO read inside a total limit per attempt, its header time noted for ALBUM_LOAD.
        assertTrue(
            album.contains(
                "withContext(Dispatchers.IO) {\n                        YouTube.album(albumId, withSongs = !hasSongs, onHeader = {\n                            headerPreview.value = it\n",
            ),
        )
        assertTrue(album.contains("} ?: Result.failure(java.util.concurrent.TimeoutException(\"album attempt timed out\"))\n            )\n                .onSuccess {"))
        assertFalse(album.contains("YouTube\n                .album(albumId, withSongs = !hasSongs)"))
        val artist = main("viewmodels/ArtistViewModel.kt")
        assertTrue(
            artist.contains(
                "withContext(Dispatchers.IO) { (kept?.let { Result.success(it) } ?: YouTube.artist(effectiveArtistId)) }\n                .onSuccess { page ->",
            ),
        )
    }

    @Test
    fun `the list pages order their songs off the main thread`() {
        val local = main("viewmodels/LocalPlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<PlaylistSong>> =")
            .substringBefore("private val _relatedItems")
        assertTrue(local.contains("}.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Lazily, emptyList())"))
        val online = main("viewmodels/OnlinePlaylistViewModel.kt").substringAfter("val playlistSongs: StateFlow<List<SongItem>> =")
            .substringBefore("val relatedItems")
        assertTrue(online.contains("}.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())"))
    }

    @Test
    fun `a new album draws its header from the first answer while its songs are read`() {
        // The same two requests in the same order: the header is handed over between them, only when the songs are asked for.
        // Row 1719 (owner 2026-12-20): ...and only when the first answer does not already list the whole album (then one request).
        val youTube = File(root, "innertube/src/main/kotlin/com/music/innertube/YouTube.kt").readText()
            .substringAfter("suspend fun album(").substringBefore("suspend fun albumSongs(")
        assertTrue(youTube.contains("withSongs: Boolean = true, onHeader: ((AlbumItem) -> Unit)? = null"))
        assertTrue(
            youTube.contains(
                "songs = if (withSongs) {\n                    AlbumPage.firstAnswerSongs(response, albumItem) ?: run {\n                        onHeader?.invoke(albumItem)\n                        albumSongs(playlistId, albumItem).getOrThrow()\n                    }\n                } else emptyList(),",
            ),
        )
        // Only on the new design's release page (not TV, not the previous design). Row 1039's wait never starts it, but keeps it
        // once it is on screen (review: hiding it then left a blank page for up to 6 s).
        val screen = main("ui/newui/AuraAlbumScreen.kt")
        assertTrue(screen.contains("(albumPreviewShown || !(lookingForBetterEdition || swapping))"))
        assertTrue(screen.contains("SideEffect { if (preview != null) albumPreviewShown = true }"))
        // Review: only in the single column (a tablet's two columns appear with the songs and would move it).
        assertTrue(screen.contains("val singleColumn = rememberAuraDetailHeaderWidth() == null"))
        assertTrue(screen.contains("headerPreview.takeIf { bitChordRelease && singleColumn && "))
        val loading = screen.substringAfter("item(key = \"aura_album_skeleton\"").substringBefore("// Row 1030 review (row 876's rule")
        assertTrue(loading.contains("AuraAlbumPreviewHeader(preview,"))
        assertTrue(loading.contains("ShimmerHost { repeat(8) { AuraDetailSkeletonRow() } }"))
        // Nothing plays, shuffles or saves before the album is here.
        val header = screen.substringAfter("private fun AuraAlbumPreviewHeader(").substringBefore("internal fun albumTypeLabelRes(")
        assertTrue(header.contains("onClick = {}, enabled = false)\n            AuraReleasePill("))
        assertTrue(header.contains("onClick = {},\n                modifier = Modifier.weight(1f),\n                enabled = false,"))
        assertTrue(header.contains("contentDescription = stringResource(R.string.add_to_library), onClick = {}, enabled = false)"))
        assertFalse(header.contains("playQueue"))
        // Review: the meta line's room is kept when YouTube gave no year (the real header always has that line).
        assertTrue(header.contains("meta = album.year?.toString().orEmpty(),"))
        assertTrue(header.contains("extras = if (album.year == null) {"))
        assertTrue(header.contains("Spacer(Modifier.height(4.dp))\n                Text(text = \" \", style = androidx.compose.material3.MaterialTheme.typography.labelMedium, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)"))
        val release = main("ui/newui/AuraBitChordRelease.kt")
        assertTrue(release.contains("if (meta.isNotBlank()) {\n                Spacer(Modifier.height(4.dp))\n                Text(\n                    text = meta,\n                    style = MaterialTheme.typography.labelMedium,"))
    }
}
