package iad1tya.echo.music.playback

import iad1tya.echo.music.models.MediaMetadata
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1725 (owner 2026-12-20, registro28): the seed artist study did not run, and nothing in the log said why. A tapped row without
 * its artists' channel ids spent the queue's one study and left the lane fill nothing to ask.
 */
class SeedStudyArtistIdTest {
    private fun song(id: String, vararg artists: Pair<String, String?>) = MediaMetadata(
        id = id, title = "t", artists = artists.map { MediaMetadata.Artist(it.second, it.first) }, duration = 0,
    )

    @Test
    fun `the queue's copy of the tapped song lends its artist ids`() {
        val tapped = song("v1", "A" to null)
        val full = song("v1", "A" to "UCabc")
        assertEquals("UCabc", anchorWithArtistIds(tapped, full).artists.first().id)
    }

    @Test
    fun `only the ids are borrowed, never the names`() {
        val tapped = song("v1", "Artista" to null, "Invitado" to null)
        val full = song("v1", "artista " to "UCa", "Otro Nombre" to "UCb")
        val out = anchorWithArtistIds(tapped, full)
        assertEquals(listOf("Artista", "Invitado"), out.artists.map { it.name })
        assertEquals(listOf("UCa", "UCb"), out.artists.map { it.id })
        // Different counts: only a name that matches lends its id.
        val three = song("v1", "X" to "UCx", "Artista" to "UCa", "Y" to "UCy")
        assertEquals(listOf("UCa", null), anchorWithArtistIds(tapped, three).artists.map { it.id })
    }

    @Test
    fun `a tapped song that has its ids, another song, or a copy without ids is left as it was`() {
        val withId = song("v1", "A" to "UCown")
        assertSame(withId, anchorWithArtistIds(withId, song("v1", "A" to "UCother")))
        val tapped = song("v1", "A" to null)
        assertSame(tapped, anchorWithArtistIds(tapped, song("v2", "B" to "UCabc")))
        assertSame(tapped, anchorWithArtistIds(tapped, song("v1", "A" to "MPLA1")))
        assertSame(tapped, anchorWithArtistIds(tapped, null))
    }

    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()

    @Test
    fun `a seed with no id does not spend the study, and every way out of the study is logged`() {
        val gate = src("playback/ExactStyleGate.kt")
        val start = gate.substringAfter("internal fun MusicService.startSeedArtistStudy(").substringBefore("\n}\n")
        assertTrue(start.indexOf("if (seed == null || seedId == null) {") in 0 until start.indexOf("st.seedStudied.compareAndSet(false, true)"))
        assertTrue(start.contains("reason=no-artist-id"))
        // Never a filler: only the song the user started from (or a collection) waits for its ids.
        assertTrue(start.contains("if (!(collection && pool.isNotEmpty()) && anchor?.id != radioAnchorMetadata?.id) {"))
        val study = gate.substringAfter("private suspend fun MusicService.studySeedArtist(").substringBefore("\n}\n")
        listOf("\"fresh-check-failed\" else \"fresh\"", "reason=offline-or-data-saver", "reason=page-failed").forEach { assertTrue(it, study.contains(it)) }
        val service = src("playback/MusicService.kt")
        assertTrue(service.contains("val idAnchor = anchorWithArtistIds(tappedAnchor, head.lastOrNull()?.metadata)"))
        assertTrue(service.contains("player.currentMediaItem?.metadata?.let { anchorWithArtistIds(it, initialStatus.items.getOrNull(initialStatus.mediaItemIndex)?.metadata) }"))
        assertTrue(service.contains("startSeedArtistStudy(idAnchor, emptyList(), collection = false, generation = myGeneration)"))
    }
}
