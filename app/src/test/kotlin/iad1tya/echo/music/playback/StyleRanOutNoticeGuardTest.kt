package iad1tya.echo.music.playback

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Row 1723 follow-up (owner 2026-12-21, «parecida, pero avisando»): when the style the queue was held to runs out, similar music
 * (family, language, faith kept) comes in and the user is told once per queue. Source-text checks on purpose: the path needs a real
 * player and YouTube's sources.
 */
class StyleRanOutNoticeGuardTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }
        .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")

    private fun main(path: String): String {
        val f = File(root, "app/src/main/kotlin/com/music/echo/$path")
        assertTrue("$path moved: update this test", f.isFile)
        return f.readText()
    }

    @Test
    fun `the gate says what it let go only for a held style, never under a chip or a mood`() {
        val gate = main("playback/ExactStyleGate.kt")
        assertTrue(gate.contains("if (languageOnly && !styleFree && !target.styles.isNullOrEmpty()) st.writeFor(generation) { st.styleLetGo = true }"))
        // Review: only the songs outside the held style count, and the start's own artists are the style.
        assertTrue(gate.contains("val offStyle = kept.filterNot { mi -> fromStart(mi) || styleOrLearned(mi.trackText())?.let { it in target.styles.orEmpty() } == true }"))
        assertTrue(gate.contains("st.writeFor(generation) { st.styleLetGo = offStyle.isNotEmpty(); st.styleLetGoIds = offStyle }"))
    }

    @Test
    fun `the notice comes once per queue, after every fallback, for songs that really landed`() {
        val engine = main("playback/RadioContinuationEngine.kt")
        assertTrue(engine.contains("exactStyle.styleLetGo = false\n            exactStyle.styleLetGoIds = null"))
        assertTrue(engine.contains("if (letGo && (letGoIds == null || toAppend.any { it.mediaId in letGoIds })) styleLetGoLanded = true"))
        val notice = engine.indexOf("if (appended && styleLetGoLanded && activeMoodParams == null && queueGeneration == seedGeneration &&")
        assertTrue("notice missing", notice >= 0)
        assertTrue("after the steer fallback", engine.indexOf("STYLE_GATE steer fallback chip=%b landed=%b") in 0 until notice)
        assertTrue("before the end-of-queue notice", notice < engine.indexOf("R.string.smart_queue_no_new_songs"))
        assertTrue(engine.contains("smartQueueStyleOutNoticeGeneration = seedGeneration"))
        assertTrue(engine.contains("R.string.smart_queue_style_ran_out"))
        assertTrue(main("playback/MusicService.kt").contains("@Volatile internal var smartQueueStyleOutNoticeGeneration = -1"))
        for (dir in listOf("values", "values-es")) {
            val f = File(root, "app/src/main/res/$dir/smart_queue_end_strings.xml")
            assertTrue("$dir string missing", f.isFile && f.readText().contains("name=\"smart_queue_style_ran_out\""))
        }
    }
}
