package iad1tya.echo.music.reco

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Row 1908 (owner 2026-12-21: «5. El modelo se mide solo», with his number: the last ~200 songs). */
class QueueModelCheckTest {
    @Test
    fun `it is trusted until 40 songs are measured, then only while it errs no more than without it`() {
        assertTrue(QueueModel.Check(0.9, 0.5, QueueModel.MIN_EXAMPLES - 1).trusted)
        assertFalse(QueueModel.Check(0.9, 0.5, QueueModel.MIN_EXAMPLES).trusted)
        assertTrue(QueueModel.Check(0.5, 0.5, 200).trusted)
        assertEquals(20.0, QueueModel.Check(0.4, 0.5, 200).gainPercent, 1e-9)
        assertEquals(-20.0, QueueModel.Check(0.6, 0.5, 200).gainPercent, 1e-9)
    }

    @Test
    fun `an untrusted model moves no song but keeps learning`() {
        val x = QueueModel.features(mapOf(QueueModel.Feature.TASTE to 1.0))
        var s = QueueModel.empty()
        repeat(QueueModel.MIN_EXAMPLES) { s = QueueModel.trained(s, x, heard = true) }
        assertTrue(QueueModel.ranks(s, x) > 0.0)
        assertEquals(0.0, QueueModel.ranks(s.copy(trusted = false), x), 0.0)
        val more = QueueModel.trained(s.copy(trusted = false), x, heard = true)
        assertEquals(s.examples + 1, more.examples)
    }

    @Test
    fun `each song is measured before it teaches, over the last 200`() {
        val x = QueueModel.features(mapOf(QueueModel.Feature.TASTE to 1.0))
        var s = QueueModel.empty()
        var losses = emptyList<Pair<Double, Double>>()
        // His songs with taste are heard, the others skipped: the model learns it and errs less than its bias alone.
        val plain = QueueModel.features(emptyMap())
        repeat(300) { i ->
            val song = if (i % 2 == 0) x else plain
            val heard = i % 2 == 0
            losses = QueueModel.checked(losses, QueueModel.predictions(s, song), heard)
            s = QueueModel.trained(s, song, heard)
        }
        assertEquals(QueueModel.CHECK_WINDOW, losses.size)
        val check = QueueModel.checkOf(losses)
        assertTrue("gain ${check.gainPercent}", check.gainPercent > 0.0 && check.trusted)
        // The store keeps the same numbers (4 decimals).
        val back = QueueModel.decodeLosses(QueueModel.encodeLosses(losses))
        assertEquals(losses.size, back.size)
        assertEquals(losses.last().first, back.last().first, 1e-4)
        assertEquals(emptyList<Pair<Double, Double>>(), QueueModel.decodeLosses(null))
        assertEquals(-kotlin.math.ln(0.25), QueueModel.logLoss(0.25, heard = true), 1e-12)
    }

    @Test
    fun `wired - measured only when a song ends, read by the queue and shown in Mi gusto`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").isFile }
        fun main(p: String) = File(root, "app/src/main/kotlin/com/music/echo/$p").readText()
        val model = main("reco/QueueModel.kt")
        assertTrue(model.contains("if (s.examples < MIN_EXAMPLES || !s.trusted) return 0.0"))
        assertTrue(model.contains("val losses = decodeLosses(p.getString(CHECK_KEY, null)).let { if (measured) checked(it, predicted, heard) else it }"))
        // «Sin él» is his own hit rate, and a song taught by a like before it ends is measured with what was predicted before.
        assertTrue(model.contains("fun predictions(s: State, x: DoubleArray): Pair<Double, Double> = predict(s, x) to s.baseRate"))
        assertTrue(model.contains("if (!measured && x !in predictedBefore) predictedBefore[x] = predictions(before, x)"))
        assertTrue(model.contains("val predicted = (if (measured) predictedBefore.remove(x) else null) ?: predictions(before, x)"))
        assertTrue(model.contains("const val CHECK_WINDOW = 200"))
        assertTrue(main("playback/ListenLearning.kt").contains("STRONG_SIGN_WEIGHT, measured = false)"))
        assertTrue(main("playback/MusicService.kt").contains("queueModel.examples >= iad1tya.echo.music.reco.QueueModel.MIN_EXAMPLES && queueModel.trusted"))
        assertTrue(main("viewmodels/MyTasteViewModel.kt").contains("iad1tya.echo.music.reco.QueueModel.check(context)"))
        val screen = main("ui/screens/settings/MyTasteScreen.kt")
        assertTrue(screen.contains("R.string.my_taste_model_check_better") && screen.contains("R.string.my_taste_model_check_worse"))
        assertTrue("a gain that rounds to 0 says «igual»", screen.contains("gain == 0 -> stringResource(R.string.my_taste_model_check_even, check.n)"))
    }
}
