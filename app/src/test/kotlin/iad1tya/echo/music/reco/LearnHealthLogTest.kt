package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1909 (owner 2026-12-21: «cada 10 canciones, una línea LEARN_HEALTH solo con números»). */
class LearnHealthLogTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
    private val learn = File(root, "app/src/main/kotlin/com/music/echo/playback/ListenLearning.kt").readText()

    @Test
    fun `every 10 songs, with the queue summary, numbers only and off the main thread`() {
        val summary = learn.substringAfter("QueueTrace.noteEnded(ended.id, artistKey, source, end, repeat)?.let {").substringBefore("\n    }\n")
        assertTrue(summary.contains("Timber.tag(TAG).i(\"QUEUE_SUMMARY %s\", it)"))
        assertTrue(summary.contains("logLearnHealth()"))
        val health = learn.substringAfter("internal fun MusicService.logLearnHealth() {").substringBefore("\n}\n")
        assertTrue(health.contains("scope.launch(Dispatchers.IO) {"))
        val line = health.substringAfter("Timber.tag(TAG).i(").substringBefore("\n            )")
        assertTrue(line.contains("\"LEARN_HEALTH model=%d heard=%d check=%.1f%% checked=%d moves=%b skipsToday=%d softLikesToday=%d map=%d\""))
        // Never a name: only counts and the model's numbers.
        for (word in listOf("title", "artistName", "name", ".id")) assertFalse(word, line.contains(word))
    }
}
