package iad1tya.echo.music.dislike

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** «Mejorar lista»: a song, artist or album marked «No me gusta» is never suggested for a playlist. */
class DislikeMatchTest {
    private val d = DislikeStore.Disliked(songs = setOf("s1"), artists = setOf("UCa"), albums = setOf("MPREb1"))

    @Test
    fun `the song, any of its artists or its album is enough`() {
        assertTrue(DislikeMatch.isDisliked(d, "s1", emptyList(), null))
        assertTrue(DislikeMatch.isDisliked(d, "s2", listOf("UCb", "UCa"), null))
        assertTrue(DislikeMatch.isDisliked(d, "s2", listOf(null), "MPREb1"))
        assertFalse(DislikeMatch.isDisliked(d, "s2", listOf("UCb", null), "MPREb2"))
        assertFalse(DislikeMatch.isDisliked(DislikeStore.Disliked(), "s1", listOf("UCa"), "MPREb1"))
    }

    @Test
    fun `a stored song without an album relation is matched by its own albumId`() {
        val song = iad1tya.echo.music.db.entities.Song(
            song = iad1tya.echo.music.db.entities.SongEntity(id = "s9", title = "T", albumId = "MPREb1"),
            artists = emptyList(),
            album = null,
        )
        assertTrue(DislikeMatch.isDisliked(d, song))
        assertFalse(DislikeMatch.isDisliked(d, song.copy(song = song.song.copy(albumId = "MPREb2"))))
    }

    @Test
    fun `every stored-song check reads the album fallback`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        fun src(path: String) = File(root, "app/src/main/kotlin/com/music/echo/$path").readText()
        assertTrue(src("viewmodels/LocalPlaylistViewModel.kt").contains("fun isDisliked(song: Song) = iad1tya.echo.music.dislike.DislikeMatch.isDisliked(disliked, song)"))
        assertTrue(src("reco/WeeklyDiscoveryWorker.kt").contains("= DislikeMatch.isDisliked(disliked, song)"))
        assertTrue(src("reco/AutoRecoPlaylistWorker.kt").contains("iad1tya.echo.music.dislike.DislikeMatch.isDisliked(d, this)"))
    }

    @Test
    fun `soft dislikes are a demotion, not a drop`() {
        val soft = DislikeStore.Disliked(softSongs = setOf("s1"), softArtists = setOf("UCa"))
        assertFalse(DislikeMatch.isDisliked(soft, "s1", listOf("UCa"), null))
    }

    @Test
    fun `the playlist suggestions check it in the local, online and both fill layers`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val src = File(root, "app/src/main/kotlin/com/music/echo/viewmodels/LocalPlaylistViewModel.kt").readText()
        val compute = src.substringAfter("private suspend fun computeSuggestions(").substringBefore("private fun recordBatchShown(")
        assertEquals("one snapshot per computation", 1, Regex("""dislikeStore\.snapshot\(\)""").findAll(compute).count())
        assertTrue("local layer", compute.contains("if (song.id in excluded || isDisliked(song)) return"))
        assertTrue("online layer", compute.contains("if (item.id in excluded || isDisliked(item)) return"))
        assertEquals(
            "recently played and library fills",
            2,
            Regex("""it\.id !in chosenSet && !isDisliked\(it\) && fitsPlaylist\(it\)""").findAll(compute).count(),
        )
    }
}
