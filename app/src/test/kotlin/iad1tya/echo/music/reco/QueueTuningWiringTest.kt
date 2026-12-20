package iad1tya.echo.music.reco

import iad1tya.echo.music.backup.LearnedBackup
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Registry row 1689 — «Que esos números se ajusten solos a ti»: the multipliers are read once per batch, only by the infinite queue's
 * own batches, applied where each weight is read (the factory constants stay, the pull's cap stays the cap), always on, reset from
 * «Mi gusto», in the backup.
 */
class QueueTuningWiringTest {
    private val root: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .firstOrNull { File(it, "settings.gradle.kts").isFile } ?: error("repo root not found")
    }

    private fun main(path: String) =
        File(root, "app/src/main/kotlin/com/music/echo/$path").also { assertTrue("$path se movió", it.isFile) }.readText()

    @Test
    fun `read once per batch and applied to the four weights, inside the existing cap`() {
        val service = main("playback/MusicService.kt")
        val ordered = service.substringAfter("internal suspend fun List<MediaItem>.orderedByTaste(").substringBefore("// Artist spacing and the exploration quota moved")
        // third fresh review: a batch built in shuffle draws no arms but still uses the user's multipliers
        assertTrue(ordered.contains("val tuneProbed = strictNoRepeat && !keepOrder && !shuffleOnNow"))
        assertTrue(service.contains("shuffleOnNow = shuffleModeEnabled // Row 1689 (third fresh review)"))
        // Owner 2026-12-20 (row 1708, «Usarlo para probar el modelo»): the weights stay at the factory value; the batch's coin tries the
        // model ON or OFF instead, only when the model could move the batch, and OFF really keeps the order without it.
        assertTrue(ordered.contains("val tune = iad1tya.echo.music.reco.QueueTuning.FACTORY"))
        assertTrue(ordered.contains("val modelDrawn = tuneProbed && queueModel != null && queueModel.examples >= iad1tya.echo.music.reco.QueueModel.MIN_EXAMPLES"))
        assertTrue(ordered.contains("val modelOn = !modelDrawn || kotlin.random.Random.nextBoolean()"))
        assertTrue(ordered.contains("if (shift != 0.0 && modelOn) { modelShift[mi.mediaId] = shift; modelMoved++ }"))
        assertTrue(service.contains("SmartLift(flags, orderStartedAt, i, tuneUpMask, modelDrawn)"))
        // the moment lift still takes what the applied hour lift left of the cap
        assertTrue(ordered.contains("- lift - hourLift).coerceAtLeast(0.0))"))
        val keyed = ordered.substringAfter("val keyed = filtered.mapIndexed { index, mi ->").substringBefore("Triple(mi, orderKey, heard)")
        assertFalse("never a read per song", keyed.contains("QueueTuning."))
        assertTrue(keyed.contains("SongChainMemory.ranks(chained, m.id, m.artists.map { it.name }) * tune.chain"))
        assertTrue(keyed.contains("RouteTaste.QUEUE_RANKS * tune.route"))
        assertTrue(keyed.contains("(iad1tya.echo.music.reco.TimeOfDayTaste.QUEUE_RANKS * tune.hour)"))
        assertTrue(keyed.contains("val lift = (learned.coerceAtLeast(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome +"))
        assertTrue(keyed.contains("learned.coerceAtMost(0.0) * iad1tya.echo.music.reco.QueueOutcomes.OUTCOME_RANKS * tune.outcome"))
        assertTrue(keyed.contains("chainLift + routeLift).coerceAtMost((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0))"))
        // Row 1691: the fifth weight, the sound lift's strength, read from the same per-batch `tune`, still under what is left of the cap.
        assertTrue(keyed.contains("iad1tya.echo.music.sound.SoundVectors.score(soundTaste, soundSnap.index, m.id), strength = tune.sound,"))
        assertTrue(keyed.contains(".coerceAtMost(((TailRerank.PULL_CAP - pull).coerceAtLeast(0.0) - lift - hourLift - momentLift).coerceAtLeast(0.0))"))
        assertTrue(keyed.contains("sound = soundLift > 0.0, // Row 1691\n                )"))
    }

    @Test
    fun `the sound weight joins the store like the others, and old records still read`() {
        val store = main("reco/QueueTuning.kt")
        assertTrue(store.contains("SOUND(QueueHitStats.Lift.SOUND),"))
        assertTrue(store.contains("finish(o)?.let { s = addBatch(s, o.mask, it, o.drawn) }"))
        assertTrue(store.contains("if (p.size == 5) p[4].toIntOrNull() ?: return null else BEFORE_SOUND,"))
        assertTrue(store.contains("acc.with(w, clamp(p.getString(w.name, null)?.toDoubleOrNull() ?: 1.0))"))
        assertTrue(store.contains("outcome=%.1f sound=%.1f"))
        val hits = main("reco/QueueHitStats.kt")
        assertTrue(hits.contains("enum class Lift { HOUR, CHAIN, ROUTE, OUTCOME, ENERGY, TASTE, GENRE, SOUND }"))
    }

    @Test
    fun `at most once a week, per profile, in the backup, no switch`() {
        val store = main("reco/QueueTuning.kt")
        assertTrue(store.contains("if (due(p.getString(KEY_WEEK, null), today)) {"))
        // third fresh review: the batch is the unit, its first songs measure it, Welch's t decides, the evidence is used up
        assertTrue(store.contains("const val FIRST_K = 5"))
        assertTrue(store.contains("const val MIN_BATCHES = 24"))
        assertTrue(store.contains("const val T_MIN = 3.0"))
        val check = store.substringAfter("fun weeklyCheck(").substringBefore("\n    }\n")
        assertTrue(check.contains("if (up.n < MIN_BATCHES || down.n < MIN_BATCHES) continue"))
        assertTrue(check.contains("if (abs(t) >= T_MIN) m = m.with(w, clamp(m.of(w) + if (t > 0) STEP else -STEP))"))
        assertTrue(check.indexOf("left.remove(aggKey(w, true))") > check.indexOf("if (abs(t) >= T_MIN)"))
        assertFalse("never with-vs-without", store.contains("lifts["))
        assertTrue(store.contains("iad1tya.echo.music.utils.GuestProfile.prefsName(PREFS)"))
        val reset = store.substringAfter("fun reset(").substringBefore("\n    }\n")
        assertTrue(reset.contains("prefs(context).edit().clear().putString(KEY_WEEK, QueueHitStats.weekKey(today)).putString(KEY_RESET, now.toString()).apply()"))
        // fourth fresh review: a closed batch never reopens, a batch from before the reset never counts, nothing closed is put back
        val record = store.substringAfter("fun recordFirstPlay(").substringBefore("\n    }\n")
        assertTrue(record.contains("if (!accepts(batchId, closedBefore, p.getString(KEY_RESET, null)?.toLongOrNull())) return"))
        assertTrue(record.indexOf("return") < record.indexOf("readOpen(p)"))
        assertTrue(record.contains("if (batchId !in ids) editor.putString(OPEN + batchId, updated.encode())"))
        assertTrue(store.contains("closedUpTo(closedBefore, ids)?.let { editor.putString(KEY_CLOSED, it.toString()) }"))
        assertFalse("always on", store.contains("dataStore") || store.contains("Enabled"))
        assertTrue("queue_tuning" in LearnedBackup.PREFS)
    }

    @Test
    fun `only the first songs of a batch that drew arms, not played in shuffle, count for the tuning`() {
        val learning = main("playback/ListenLearning.kt")
        val learn = learning.substringAfter("internal fun MusicService.learnListening(").substringBefore("\n}\n")
        assertTrue(learn.contains("if (endedLift != null && endedLift.probed && endedLift.position < QueueTuning.FIRST_K && !endedShuffled) {"))
        assertTrue(learn.contains("QueueTuning.recordFirstPlay(this@learnListening, endedLift.batch, endedLift.upMask, hit)"))
        assertTrue(learn.indexOf("if (!step.allowed) return") < learn.indexOf("QueueTuning.recordFirstPlay("))
        assertTrue(learn.contains("shuffleOnNow = s.currentShuffled"))
    }

    /** Row 1708, fresh review: idle batches still close, the line waits for enough batches, a reset clears it on screen. */
    @Test
    fun `the model test closes idle batches, waits for enough batches and refreshes after a reset`() {
        val store = main("reco/QueueTuning.kt")
        val test = store.substringAfter("fun modelTest(").substringBefore("\n    }\n")
        assertTrue(test.contains("val idle = toClose(open, null, now)"))
        val vm = main("viewmodels/MyTasteViewModel.kt")
        assertTrue(vm.contains("it.first.n >= iad1tya.echo.music.reco.QueueTuning.MODEL_TEST_MIN && it.second.n >= iad1tya.echo.music.reco.QueueTuning.MODEL_TEST_MIN"))
        assertTrue(vm.contains("withContext(Dispatchers.Main) { load(); onDone() }"))
        for (loc in listOf("values", "values-es")) {
            assertTrue(File(root, "app/src/main/res/$loc/strings.xml").readText().contains("name=\"my_taste_model_test\""))
        }
    }

    @Test
    fun `«Mi gusto» resets them with one tap, in English and Spanish`() {
        val vm = main("viewmodels/MyTasteViewModel.kt")
        assertTrue(vm.contains("runCatching { QueueTuning.reset(context) }"))
        val screen = main("ui/screens/settings/MyTasteScreen.kt")
        assertTrue(screen.contains("ActionLog.tap(ActionId.MYTASTE_RESET_TUNING)"))
        assertTrue(screen.contains("viewModel.resetTuning {"))
        for (loc in listOf("values", "values-es")) {
            val res = File(root, "app/src/main/res/$loc/strings.xml").readText()
            for (k in listOf("my_taste_reset_tuning", "my_taste_reset_tuning_note", "my_taste_reset_tuning_done")) assertTrue("$loc $k", res.contains("name=\"$k\""))
        }
        assertTrue(File(root, "app/src/main/res/values-es/strings.xml").readText()
            .contains("<string name=\"my_taste_reset_tuning\">Volver a los valores de fábrica</string>"))
    }
}
