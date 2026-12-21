package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Owner 2026-12-21: «mínimo 100 canciones y después puede ir variando»; chose «Buscar más a fondo, sin cambiar». [StyleHold].
 */
class StyleHoldTest {

    @Test
    fun holdsOnlyAKnownStyleAndOnlyForTheFirstHundredSongs() {
        assertTrue(StyleHold.holds(setOf("reggaeton"), 0))
        assertTrue(StyleHold.holds(setOf("reggaeton"), 99))
        assertFalse(StyleHold.holds(setOf("reggaeton"), 100))
        assertFalse(StyleHold.holds(null, 0))
        assertFalse(StyleHold.holds(emptySet(), 0))
        // A learned style has no search of its own (row 1670): it holds nothing, alone; next to a known one the known one holds.
        assertFalse(StyleHold.holds(setOf(MusicStyle.LEARNED_PREFIX + "zydeco"), 10))
        assertTrue(StyleHold.holds(listOf(MusicStyle.LEARNED_PREFIX + "zydeco", "cumbia"), 10))
    }

    @Test
    fun theEngineSearchesDeeperBeforeItLetsTheStyleGo() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val hold = engine.indexOf("if (!appended && !artistLockExhausted && !exactStyle.styleHoldSpent && iad1tya.echo.music.reco.StyleHold.holds(heldStyles, queueAddedIds.size)) {")
        // The styles the queue follows now: a request's or the user's correction too (review).
        assertTrue(engine.contains("val heldStyles = exactStyle.follow.value?.applied ?: exactStyle.lockedStyles"))
        val yt1 = engine.lastIndexOf("if (!appended && !artistLockExhausted && !lastSourcesTried) appended = tryYouTubeAutoplay(level = 1)")
        val relax2 = engine.indexOf("            relaxLevel = 2\n            appended = trySources()")
        assertTrue(hold > 0 && yt1 in 1 until hold && hold < relax2)
        val block = engine.substring(hold, relax2)
        assertTrue(block.contains("val deeper = tryContinuationSearch() || tryContinuationSearch()"))
        // Review (rule 7): spent once, not asked again in this queue; a new queue starts over.
        assertTrue(block.contains("if (!deeper && queueGeneration == seedGeneration) exactStyle.styleHoldSpent = true"))
        val gate = File(root, "app/src/main/kotlin/com/music/echo/playback/ExactStyleGate.kt").readText()
        assertTrue(gate.substringAfter("fun resetForNewQueue() {").substringBefore("\n    }").contains("styleHoldSpent = false"))
        // Review: in the engine's batches no unproven filler stands in while the style holds.
        assertTrue(gate.contains("holdEmpty = site == \"appendSeed\" && iad1tya.echo.music.reco.StyleHold.holds(gateTarget.styles, queueAddedIds.size),"))
        assertTrue(block.contains("Timber.tag(TAG).i(\"STYLE_HOLD deeper search landed=%b added=%d\", appended, queueAddedIds.size)"))
    }

    @Test
    fun keepStyleGivesNothingInsteadOfTheFillerWhileTheStyleHolds() {
        val tier = mapOf("filler" to 3, "stranger" to 2)
        val kept = listOf("filler", "stranger")
        assertEquals(kept, ContextLane.keepStyle(kept, { tier[it] }, { false }))
        assertTrue(ContextLane.keepStyle(kept, { tier[it] }, { false }, holdEmpty = true).isEmpty())
        // Proven songs and the start's artists still pass while it holds.
        assertEquals(listOf("proven"), ContextLane.keepStyle(listOf("proven", "filler"), { if (it == "proven") 0 else 3 }, { false }, holdEmpty = true))
    }
}
