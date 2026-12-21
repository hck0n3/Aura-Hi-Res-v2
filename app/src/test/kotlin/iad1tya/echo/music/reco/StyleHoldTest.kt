package iad1tya.echo.music.reco

import java.io.File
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
        assertTrue(StyleHold.holds(setOf(MusicStyle.LEARNED_PREFIX + "zydeco"), 10))
    }

    @Test
    fun theEngineSearchesDeeperBeforeItLetsTheStyleGo() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
        val engine = File(root, "app/src/main/kotlin/com/music/echo/playback/RadioContinuationEngine.kt").readText()
        val hold = engine.indexOf("if (!appended && !artistLockExhausted && iad1tya.echo.music.reco.StyleHold.holds(exactStyle.lockedStyles, queueAddedIds.size)) {")
        val yt1 = engine.lastIndexOf("if (!appended && !artistLockExhausted && !lastSourcesTried) appended = tryYouTubeAutoplay(level = 1)")
        val relax2 = engine.indexOf("            relaxLevel = 2\n            appended = trySources()")
        assertTrue(hold > 0 && yt1 in 1 until hold && hold < relax2)
        val block = engine.substring(hold, relax2)
        assertTrue(block.contains("val deeper = tryContinuationSearch() || tryContinuationSearch()"))
        assertTrue(block.contains("Timber.tag(TAG).i(\"STYLE_HOLD deeper search landed=%b added=%d\", appended, queueAddedIds.size)"))
    }
}
