package iad1tya.echo.music.reco

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Row 1723 (owner 2026-12-20: «la cola si o si se termina desviando»; chose «más estricta + buscar más»): with the starting style
 * known, the style-unproven filler leaves; the start's own artists stay; only an empty result keeps the old batch.
 */
class KeepStyleTest {
    private val tier = mapOf("proven" to 0, "langOpen" to 1, "filler" to 2, "stranger" to 3, "startArtist" to 3)
    private fun keep(items: List<String>) = ContextLane.keepStyle(items, { tier[it] }, { it == "startArtist" })

    @Test
    fun `proven songs and the start's artists stay, the unproven filler leaves`() {
        assertEquals(listOf("proven", "langOpen", "startArtist"), keep(listOf("proven", "langOpen", "filler", "stranger", "startArtist")))
    }

    @Test
    fun `the queue never runs dry`() {
        assertEquals(listOf("filler", "stranger"), keep(listOf("filler", "stranger")))
        assertEquals(emptyList<String>(), keep(emptyList()))
        // Review: with nothing proven, the start's other songs come before the strangers.
        assertEquals(
            listOf("startArtist"),
            ContextLane.keepStyle(listOf("filler", "stranger"), { tier[it] }, { it == "startArtist" }, spare = listOf("other", "startArtist")),
        )
    }

    @Test
    fun `wired into the live gate after the filler cap, and the start's artists are searched`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.contains("val strictStyle = lane.stylesKnown && !styleFree && !languageOnly && site != \"override\""))
        assertTrue(gate.contains("capped, { styleTierById[it.mediaId] }, ::fromStart,"))
        assertTrue(gate.contains("if (n in kept) startFill.add(all[i].mediaId)"))
        assertTrue(gate.contains("val chosen = if (!strictStyle) capped else ContextLane.keepStyle("))
        assertTrue(gate.contains("for (k in start until all.size) if (ownSong(all[k]) || sameStyle(all[k])) startFill.add(all[k].mediaId)"))
        // Second review: a neighbour of unknown style is not the start.
        assertTrue(gate.contains("fun fromStart(mi: MediaItem) = mi.mediaId in startFill || ownSong(mi) || (isNear(mi) && sameStyle(mi))"))
        assertTrue(gate.contains("if (exactCount() < minMatches && (lane.extra || lane.stylesKnown)) {"))
    }
}
