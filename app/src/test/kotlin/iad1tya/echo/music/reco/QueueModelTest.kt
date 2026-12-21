package iad1tya.echo.music.reco

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random
import iad1tya.echo.music.reco.QueueModel.Feature as F

/** Row 1706: the queue's on-phone model learns which signals predict this user's listening. */
class QueueModelTest {
    @Test
    fun `it moves nothing until it learned from enough songs`() {
        var s = QueueModel.empty()
        val x = QueueModel.features(mapOf(F.AURA to 1.0))
        repeat(QueueModel.MIN_EXAMPLES - 1) { s = QueueModel.trained(s, x, heard = true) }
        assertEquals(0.0, QueueModel.ranks(s, x), 0.0)
        s = QueueModel.trained(s, x, heard = true)
        assertEquals(QueueModel.MIN_EXAMPLES, s.examples)
    }

    @Test
    fun `a signal that predicts his listening lifts, one that predicts skips sinks, both bounded`() {
        // He hears the songs the hour lifts, and skips the ones the sound lifts (whatever the factory weights say).
        val rnd = Random(7)
        var s = QueueModel.empty()
        repeat(600) {
            val hour = rnd.nextBoolean()
            val sound = rnd.nextBoolean()
            val heard = when {
                hour && !sound -> rnd.nextDouble() < 0.9
                !hour && sound -> rnd.nextDouble() < 0.1
                else -> rnd.nextDouble() < 0.5
            }
            s = QueueModel.trained(s, QueueModel.features(mapOf(F.HOUR to if (hour) 1.0 else 0.0, F.SOUND to if (sound) 1.0 else 0.0)), heard)
        }
        val hourSong = QueueModel.ranks(s, QueueModel.features(mapOf(F.HOUR to 1.0)))
        val soundSong = QueueModel.ranks(s, QueueModel.features(mapOf(F.SOUND to 1.0)))
        assertTrue("hour lifts: $hourSong", hourSong > 1.0)
        assertTrue("sound sinks: $soundSong", soundSong < -1.0)
        assertTrue(hourSong <= QueueModel.MAX_RANKS && soundSong >= -QueueModel.MAX_RANKS)
        assertTrue(s.weights[F.HOUR.ordinal] > 0.0 && s.weights[F.SOUND.ordinal] < 0.0)
    }

    @Test
    fun `features stay within -1 and 1, and a stored model survives new features`() {
        val x = QueueModel.features(mapOf(F.TASTE to 7.0, F.ROUTE to -3.0, F.SOUND to Double.NaN))
        assertEquals(1.0, x[F.BIAS.ordinal], 0.0)
        assertEquals(1.0, x[F.TASTE.ordinal], 0.0)
        assertEquals(-1.0, x[F.ROUTE.ordinal], 0.0)
        assertEquals(0.0, x[F.SOUND.ordinal], 0.0)
        val s = QueueModel.trained(QueueModel.empty(), x, heard = true)
        val back = QueueModel.decode(QueueModel.encode(s))!!
        assertArrayEquals(s.weights, back.weights, 0.0)
        assertEquals(1, back.heard)
        val older = QueueModel.decode("5,3,0.1,0.2")!!
        assertEquals(QueueModel.SIZE, older.weights.size)
        assertEquals(0.2, older.weights[1], 0.0)
        assertEquals(0.0, older.weights[2], 0.0)
        assertEquals(null, QueueModel.decode("x,1"))
    }

    @Test
    fun `the queue reads it once per batch, applies it to the order and learns from each song's outcome`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "app/src/main").isDirectory }
        fun src(p: String) = File(root, "app/src/main/kotlin/com/music/echo/$p").readText()
        val service = src("playback/MusicService.kt")
        assertTrue(service.contains("withContext(Dispatchers.IO) { iad1tya.echo.music.reco.QueueModel.current(this@MusicService) }"))
        assertTrue(service.contains("}.map { t -> modelShift[t.first.mediaId]?.let { Triple(t.first, t.second + it, t.third) } ?: t }"))
        assertTrue("up only inside the cap", service.contains("((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift - momentLift - soundLift - mapLift).coerceAtLeast(0.0),"))
        assertTrue(service.contains("val up = if (offGenre || offFaith || soft > 0.0) 0.0 else guess.coerceAtLeast(0.0)"))
        assertTrue(service.contains(".apply { features = batchFeatures[mi.mediaId] }"))
        val learning = src("playback/ListenLearning.kt")
        assertTrue(learning.contains("if (features != null && !endedShuffled) {"))
        assertTrue(learning.contains("QueueModel.learn(this@learnListening, features, hit, weight)"))
        assertTrue(src("viewmodels/MyTasteViewModel.kt").contains("iad1tya.echo.music.reco.QueueModel.reset(context)"))
        assertTrue(src("backup/LearnedBackup.kt").contains("\"queue_model\","))
    }
}
