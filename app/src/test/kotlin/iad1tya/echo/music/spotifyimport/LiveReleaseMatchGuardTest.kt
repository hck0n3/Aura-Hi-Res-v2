package iad1tya.echo.music.spotifyimport

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Registry row 1781 (owner 2026-12-21: «si trae de Apple Music los en vivo, que los traiga en vivo a YouTube y no las versiones
 * estudio»): the wiring that keeps a live release's songs live — the behaviour itself is pinned by SpotifyTrackMatcherTest and
 * UploadedVideoMatchTest.
 */
class LiveReleaseMatchGuardTest {

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `only a candidate of the same kind, live or studio, is taken`() {
        val matcher = main("spotifyimport/SpotifyTrackMatcher.kt")
        assertTrue(matcher.contains("val sameKind = sameKind(source.title, source.album, candidate.title, candidate.album)"))
        assertTrue(matcher.contains("val ranked = scored.filter { it.sameKind }"))
        assertTrue("every candidate still counts for the margin", matcher.contains("val runnerUp = scored.firstOrNull { it !== best && !sameRecording(best, it) }"))
    }

    @Test
    fun `uploads, kept matches and Spotify releases read the album`() {
        val uploads = main("spotifyimport/UploadedVideoMatch.kt")
        assertTrue(uploads.contains("val albumLive = !SpotifyTrackMatcher.isLiveText(title) && SpotifyTrackMatcher.isLiveAlbum(album)"))
        val resolver = main("viewmodels/ArtistListResolver.kt")
        assertTrue(resolver.contains("SpotifyTrackMatcher.sameKind(track.name, track.album?.name, kept.title, kept.album?.name)"))
        assertTrue(resolver.contains("compact(it.withAlbum(albumName))"))
        assertTrue(resolver.contains("album.tracks?.items.orEmpty().map { it.withAlbum(album.name) }"))
    }

    @Test
    fun `Ao Vivo is a live edition`() {
        assertTrue(main("viewmodels/ArtistItemsViewModel.kt").contains("ao\\\\s*vivo"))
    }
}
