package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1653 (owner 2026-12-17 «No es cristiana», «que no mezcle lo cristiano con lo secular»; 2026-12-18 «no dejes nada pendiente»):
 * the user's secular correction in «Siguiendo» removes at once the proven-Christian songs the smart queue itself already added after
 * the current one (also where the gate stood down and never recorded them), in play order, sparing the current song, the next one
 * while it is preloaded or blending, the context's own artists and the user's own songs. «Es cristiana» removes nothing.
 */
class FaithCorrectionQueueDropGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    private val gate by lazy { File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText() }

    private fun body(signature: String) = gate.substringAfter(signature).substringBefore("\n}\n")

    @Test
    fun `only the secular correction drops, after the usual re-judging`() {
        val set = body("internal fun MusicService.setExactFaithOverride(christian: Boolean) {")
        assertTrue(set.indexOf("setExactStyleOverride(st.override, teach = false)") in 0 until set.indexOf("dropQueuedProvenChristian("))
        assertTrue(set.contains("if (!christian) {"))
        assertTrue(set.contains("scope.launch(Dispatchers.IO + SilentHandler) { dropQueuedProvenChristian(generation) }"))
        assertEquals(1, Regex("""dropQueuedProvenChristian\(generation\)""").findAll(gate).count())
    }

    @Test
    fun `only the queue's own proven-Christian songs leave, in play order, sparing the current and a blending next`() {
        val drop = body("private suspend fun MusicService.dropQueuedProvenChristian(generation: Int) {")
        // Never the user's songs: only what the infinite queue appended or the gate let in.
        assertTrue(drop.contains(".filter { it.mediaId in queueAddedIds || it.mediaId in st.gatedIds }"))
        assertTrue(drop.contains("indicesInPlayOrder(forward = true).orEmpty().drop(if (spareNext) 1 else 0)"))
        assertTrue(drop.contains("val spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null"))
        assertTrue(drop.contains("removeQueuedAfterCurrent(drop, spareNext = isCrossfading || fadingPlayer != null || secondaryPlayer != null)"))
        // PROVEN only (every stored source; a name or a word never counts), and never the context's own artists.
        assertTrue(drop.contains("iad1tya.echo.music.reco.ArtistFaith.of(faithSources, christianTags, t.primary) == true"))
        assertTrue(drop.contains("!t.artists.any { it.trim().lowercase() in ownArtists }"))
        assertFalse(drop.contains("laneOf"))
        // Still this queue and still secular, checked before reading and again before removing.
        assertEquals(2, Regex("""queueGeneration != generation \|\| st\.faithOverride != false""").findAll(drop).count())
        // Counts only in the shared log.
        assertTrue(drop.contains("removed=%d of %d\", removed, tail.size)"))
    }
}
